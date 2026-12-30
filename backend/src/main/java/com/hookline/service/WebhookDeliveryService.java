package com.hookline.service;

import com.hookline.config.HooklineDeliveryProperties;
import com.hookline.domain.DeliveryAttempt;
import com.hookline.domain.DeliveryAttemptStatus;
import com.hookline.domain.Event;
import com.hookline.domain.EventStatus;
import com.hookline.domain.Tenant;
import com.hookline.domain.WebhookEndpoint;
import com.hookline.messaging.DeliveryJob;
import com.hookline.messaging.WebhookDeliveryPublisher;
import com.hookline.repository.DeliveryAttemptRepository;
import com.hookline.repository.EventRepository;
import com.hookline.repository.TenantRepository;
import com.hookline.repository.WebhookEndpointRepository;
import com.hookline.security.CryptoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
public class WebhookDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryService.class);

    public static final String SIGNATURE_HEADER = "X-Hookline-Signature";
    public static final String EVENT_ID_HEADER = "X-Hookline-Event-Id";
    public static final String EVENT_TYPE_HEADER = "X-Hookline-Event-Type";
    public static final String DELIVERY_ATTEMPT_HEADER = "X-Hookline-Delivery-Attempt";

    private final EventRepository eventRepository;
    private final WebhookEndpointRepository webhookEndpointRepository;
    private final TenantRepository tenantRepository;
    private final DeliveryAttemptRepository deliveryAttemptRepository;
    private final CryptoService cryptoService;
    private final WebhookDeliveryPublisher publisher;
    private final HooklineDeliveryProperties properties;
    private final RestClient webhookRestClient;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public WebhookDeliveryService(
            EventRepository eventRepository,
            WebhookEndpointRepository webhookEndpointRepository,
            TenantRepository tenantRepository,
            DeliveryAttemptRepository deliveryAttemptRepository,
            CryptoService cryptoService,
            WebhookDeliveryPublisher publisher,
            HooklineDeliveryProperties properties,
            RestClient webhookRestClient,
            ObjectMapper objectMapper,
            TransactionTemplate transactionTemplate
    ) {
        this.eventRepository = eventRepository;
        this.webhookEndpointRepository = webhookEndpointRepository;
        this.tenantRepository = tenantRepository;
        this.deliveryAttemptRepository = deliveryAttemptRepository;
        this.cryptoService = cryptoService;
        this.publisher = publisher;
        this.properties = properties;
        this.webhookRestClient = webhookRestClient;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
    }

    public void deliver(DeliveryJob job) {
        Optional<Event> eventOpt = eventRepository.findByIdAndTenantId(job.eventId(), job.tenantId());
        Optional<WebhookEndpoint> endpointOpt = webhookEndpointRepository.findById(job.endpointId());
        Optional<Tenant> tenantOpt = tenantRepository.findById(job.tenantId());

        if (eventOpt.isEmpty() || endpointOpt.isEmpty() || tenantOpt.isEmpty()) {
            log.warn("Skipping delivery job {}: missing event, endpoint, or tenant", job);
            return;
        }

        Event event = eventOpt.get();
        WebhookEndpoint endpoint = endpointOpt.get();
        Tenant tenant = tenantOpt.get();

        if (!endpoint.isActive() || !tenant.isActive()) {
            log.info("Skipping delivery job {}: endpoint or tenant is inactive", job);
            return;
        }

        String signingSecret = cryptoService.decrypt(tenant.getSigningSecretEncrypted());
        String rawJsonPayload = objectMapper.writeValueAsString(event.getPayload());
        long timestamp = Instant.now().getEpochSecond();
        String hmacHex = cryptoService.hmacSha256Hex(signingSecret, timestamp + "." + rawJsonPayload);
        String signatureHeader = "t=" + timestamp + ",v1=" + hmacHex;

        Instant start = Instant.now();
        Integer responseStatus = null;
        String responseBody = null;
        String errorMessage = null;
        boolean succeeded = false;

        try {
            HttpResult httpResult = webhookRestClient.post()
                    .uri(endpoint.getUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(SIGNATURE_HEADER, signatureHeader)
                    .header(EVENT_ID_HEADER, event.getId().toString())
                    .header(EVENT_TYPE_HEADER, event.getEventType())
                    .header(DELIVERY_ATTEMPT_HEADER, String.valueOf(job.attemptNumber()))
                    .body(rawJsonPayload)
                    .exchange((req, res) -> {
                        int statusCode = res.getStatusCode().value();
                        String body = new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8);
                        return new HttpResult(statusCode, body);
                    });

            if (httpResult != null) {
                responseStatus = httpResult.statusCode();
                responseBody = truncate(httpResult.body(), properties.maxResponseBodyLength());
                succeeded = responseStatus >= 200 && responseStatus < 300;
                if (!succeeded) {
                    errorMessage = "Endpoint returned HTTP " + responseStatus;
                }
            } else {
                errorMessage = "Empty HTTP response from endpoint";
            }
        } catch (Exception ex) {
            errorMessage = truncate(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName(), 1024);
            log.warn("Webhook delivery failed for event={} endpoint={} attempt={}: {}",
                    event.getId(), endpoint.getId(), job.attemptNumber(), errorMessage);
        }

        long latencyMs = Duration.between(start, Instant.now()).toMillis();

        final Integer finalStatus = responseStatus;
        final String finalBody = responseBody;
        final String finalError = errorMessage;

        if (succeeded) {
            transactionTemplate.executeWithoutResult(tx -> {
                deliveryAttemptRepository.save(new DeliveryAttempt(
                        event,
                        endpoint,
                        job.attemptNumber(),
                        finalStatus,
                        finalBody,
                        latencyMs,
                        null,
                        DeliveryAttemptStatus.SUCCESS
                ));
                Event managedEvent = eventRepository.findById(event.getId()).orElseThrow();
                managedEvent.setStatus(EventStatus.DELIVERED);
                eventRepository.save(managedEvent);
            });
            return;
        }

        if (job.attemptNumber() < properties.maxAttempts()) {
            transactionTemplate.executeWithoutResult(tx -> deliveryAttemptRepository.save(new DeliveryAttempt(
                    event,
                    endpoint,
                    job.attemptNumber(),
                    finalStatus,
                    finalBody,
                    latencyMs,
                    finalError,
                    DeliveryAttemptStatus.RETRYING
            )));
            DeliveryJob nextJob = new DeliveryJob(
                    job.eventId(),
                    job.endpointId(),
                    job.tenantId(),
                    job.attemptNumber() + 1
            );
            publisher.publishRetry(nextJob);
        } else {
            transactionTemplate.executeWithoutResult(tx -> {
                deliveryAttemptRepository.save(new DeliveryAttempt(
                        event,
                        endpoint,
                        job.attemptNumber(),
                        finalStatus,
                        finalBody,
                        latencyMs,
                        finalError,
                        DeliveryAttemptStatus.FAILED
                ));
                Event managedEvent = eventRepository.findById(event.getId()).orElseThrow();
                managedEvent.setStatus(EventStatus.DLQ);
                eventRepository.save(managedEvent);
            });
            publisher.publishToDlq(job);
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private record HttpResult(int statusCode, String body) {
    }
}
