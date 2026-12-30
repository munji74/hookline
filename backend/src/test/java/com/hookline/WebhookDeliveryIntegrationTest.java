package com.hookline;

import com.hookline.domain.DeliveryAttempt;
import com.hookline.domain.DeliveryAttemptStatus;
import com.hookline.domain.Event;
import com.hookline.domain.EventStatus;
import com.hookline.repository.DeliveryAttemptRepository;
import com.hookline.repository.EventRepository;
import com.hookline.security.CryptoService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class WebhookDeliveryIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CryptoService cryptoService;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private DeliveryAttemptRepository deliveryAttemptRepository;

    private HttpServer mockWebhookServer;
    private String webhookUrl;
    private final AtomicInteger mockResponseStatus = new AtomicInteger(200);
    private final List<ReceivedRequest> receivedRequests = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startMockWebhookServer() throws IOException {
        receivedRequests.clear();
        mockResponseStatus.set(200);

        mockWebhookServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockWebhookServer.createContext("/webhook", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            receivedRequests.add(new ReceivedRequest(
                    exchange.getRequestHeaders().getFirst("X-Hookline-Signature"),
                    exchange.getRequestHeaders().getFirst("X-Hookline-Event-Id"),
                    exchange.getRequestHeaders().getFirst("X-Hookline-Event-Type"),
                    exchange.getRequestHeaders().getFirst("X-Hookline-Delivery-Attempt"),
                    body
            ));

            int status = mockResponseStatus.get();
            byte[] responseBytes = (status >= 200 && status < 300 ? "{\"ok\":true}" : "{\"error\":\"downstream\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, responseBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(responseBytes);
            }
        });
        mockWebhookServer.start();
        webhookUrl = "http://127.0.0.1:" + mockWebhookServer.getAddress().getPort() + "/webhook";
    }

    @AfterEach
    void stopMockWebhookServer() {
        if (mockWebhookServer != null) {
            mockWebhookServer.stop(0);
        }
    }

    @Test
    void happyPathDeliversSignedWebhookAndRecordsSuccessAttempt() throws Exception {
        TenantCredentials creds = createTenant("Delivery Happy Tenant", 60);
        registerEndpoint(creds.apiKey(), webhookUrl, List.of("payment.succeeded"));

        MvcResult ingestResult = mockMvc.perform(post("/api/v1/events")
                        .header("X-API-Key", creds.apiKey())
                        .header("Idempotency-Key", "deliver-ok-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "payment.succeeded",
                                  "payload": {
                                    "paymentId": "pay_999",
                                    "amount": 2500
                                  }
                                }
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn();

        UUID eventId = UUID.fromString(
                objectMapper.readTree(ingestResult.getResponse().getContentAsString()).get("id").asString()
        );

        awaitUntil(() -> eventRepository.findById(eventId)
                .map(Event::getStatus)
                .filter(s -> s == EventStatus.DELIVERED)
                .isPresent(), Duration.ofSeconds(15));

        assertThat(receivedRequests).hasSize(1);
        ReceivedRequest req = receivedRequests.getFirst();
        assertThat(req.eventId()).isEqualTo(eventId.toString());
        assertThat(req.eventType()).isEqualTo("payment.succeeded");
        assertThat(req.deliveryAttempt()).isEqualTo("1");
        assertThat(req.signature()).matches("^t=\\d+,v1=[0-9a-f]{64}$");

        // Independently verify HMAC-SHA256 signature
        String[] parts = req.signature().split(",");
        String timestamp = parts[0].substring(2);
        String providedHmac = parts[1].substring(3);
        String expectedHmac = cryptoService.hmacSha256Hex(creds.signingSecret(), timestamp + "." + req.body());
        assertThat(providedHmac).isEqualTo(expectedHmac);

        // Verify GET /api/v1/events/{id}/attempts
        mockMvc.perform(get("/api/v1/events/{id}/attempts", eventId)
                        .header("X-API-Key", creds.apiKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].attemptNumber").value(1))
                .andExpect(jsonPath("$[0].responseStatus").value(200))
                .andExpect(jsonPath("$[0].status").value("SUCCESS"));

        // Replaying an already DELIVERED event must return 409 Conflict
        mockMvc.perform(post("/api/v1/events/{id}/replay", eventId)
                        .header("X-API-Key", creds.apiKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void failedDeliveriesRetryToDlqAndReplaySucceedsAfterRecovery() throws Exception {
        TenantCredentials creds = createTenant("Delivery Retry Tenant", 60);
        registerEndpoint(creds.apiKey(), webhookUrl, List.of("*"));
        mockResponseStatus.set(500);

        MvcResult ingestResult = mockMvc.perform(post("/api/v1/events")
                        .header("X-API-Key", creds.apiKey())
                        .header("Idempotency-Key", "deliver-dlq-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "payment.failed",
                                  "payload": {
                                    "paymentId": "pay_fail_01",
                                    "reason": "insufficient_funds"
                                  }
                                }
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn();

        UUID eventId = UUID.fromString(
                objectMapper.readTree(ingestResult.getResponse().getContentAsString()).get("id").asString()
        );

        // Wait for all 3 attempts to fail and event to land in DLQ
        awaitUntil(() -> eventRepository.findById(eventId)
                .map(Event::getStatus)
                .filter(s -> s == EventStatus.DLQ)
                .isPresent(), Duration.ofSeconds(15));

        List<DeliveryAttempt> dlqAttempts = deliveryAttemptRepository.findByEventIdOrderByCreatedAtAscAttemptNumberAsc(eventId);
        assertThat(dlqAttempts).hasSize(3);
        assertThat(dlqAttempts).extracting(DeliveryAttempt::getAttemptNumber).containsExactly(1, 2, 3);
        assertThat(dlqAttempts).extracting(DeliveryAttempt::getStatus)
                .containsExactly(DeliveryAttemptStatus.RETRYING, DeliveryAttemptStatus.RETRYING, DeliveryAttemptStatus.FAILED);

        // Switch downstream server back to 200 OK and replay
        mockResponseStatus.set(200);

        mockMvc.perform(post("/api/v1/events/{id}/replay", eventId)
                        .header("X-API-Key", creds.apiKey()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").value(eventId.toString()))
                .andExpect(jsonPath("$.status").value("QUEUED"));

        awaitUntil(() -> eventRepository.findById(eventId)
                .map(Event::getStatus)
                .filter(s -> s == EventStatus.DELIVERED)
                .isPresent(), Duration.ofSeconds(15));

        mockMvc.perform(get("/api/v1/events/{id}/attempts", eventId)
                        .header("X-API-Key", creds.apiKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[3].attemptNumber").value(1))
                .andExpect(jsonPath("$[3].responseStatus").value(200))
                .andExpect(jsonPath("$[3].status").value("SUCCESS"));
    }

    private void awaitUntil(BooleanSupplier condition, Duration timeout) throws InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(50);
        }
        assertThat(condition.getAsBoolean()).as("Condition not met within " + timeout).isTrue();
    }

    private TenantCredentials createTenant(String name, int rateLimitPerMinute) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "rateLimitPerMinute": %d
                                }
                                """.formatted(name, rateLimitPerMinute)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return new TenantCredentials(
                UUID.fromString(json.get("id").asString()),
                json.get("apiKey").asString(),
                json.get("signingSecret").asString()
        );
    }

    private void registerEndpoint(String apiKey, String url, List<String> eventTypes) throws Exception {
        String eventTypesJson = objectMapper.writeValueAsString(eventTypes);
        mockMvc.perform(post("/api/v1/endpoints")
                        .header("X-API-Key", apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "url": "%s",
                                  "eventTypes": %s
                                }
                                """.formatted(url, eventTypesJson)))
                .andExpect(status().isCreated());
    }

    private record TenantCredentials(UUID tenantId, String apiKey, String signingSecret) {
    }

    private record ReceivedRequest(
            String signature,
            String eventId,
            String eventType,
            String deliveryAttempt,
            String body
    ) {
    }
}
