package com.hookline;

import com.hookline.domain.DeliveryAttempt;
import com.hookline.domain.DeliveryAttemptStatus;
import com.hookline.domain.Event;
import com.hookline.domain.EventStatus;
import com.hookline.domain.Tenant;
import com.hookline.domain.WebhookEndpoint;
import com.hookline.repository.DeliveryAttemptRepository;
import com.hookline.repository.EventRepository;
import com.hookline.repository.TenantRepository;
import com.hookline.repository.WebhookEndpointRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SchemaAndRepositoryIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private WebhookEndpointRepository webhookEndpointRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private DeliveryAttemptRepository deliveryAttemptRepository;

    @Test
    @Transactional
    void contextLoadsLiquibaseMigratesAndRepositoriesPersistAllEntities() {
        Tenant tenant = tenantRepository.saveAndFlush(new Tenant(
                "Acme Payments",
                "sha256:api-key-hash-001",
                "enc:signing-secret-001",
                120
        ));

        assertThat(tenant.getId()).isNotNull();
        assertThat(tenant.getCreatedAt()).isNotNull();
        assertThat(tenant.getUpdatedAt()).isNotNull();
        assertThat(tenantRepository.findByApiKeyHash("sha256:api-key-hash-001"))
                .isPresent()
                .get()
                .extracting(Tenant::getName, Tenant::getRateLimitPerMinute, Tenant::isActive)
                .containsExactly("Acme Payments", 120, true);

        WebhookEndpoint endpoint = webhookEndpointRepository.saveAndFlush(new WebhookEndpoint(
                tenant,
                "https://hooks.acme.example/payments",
                List.of("payment.succeeded", "payment.failed")
        ));

        assertThat(endpoint.getId()).isNotNull();
        List<WebhookEndpoint> activeEndpoints = webhookEndpointRepository.findByTenantIdAndActiveTrue(tenant.getId());
        assertThat(activeEndpoints).hasSize(1);
        assertThat(activeEndpoints.getFirst().getEventTypes())
                .containsExactly("payment.succeeded", "payment.failed");

        Event event = eventRepository.saveAndFlush(new Event(
                tenant,
                "idem-key-001",
                "payment.succeeded",
                Map.of("amount", 4999, "currency", "USD"),
                EventStatus.RECEIVED
        ));

        assertThat(event.getId()).isNotNull();
        assertThat(eventRepository.findByTenantIdAndIdempotencyKey(tenant.getId(), "idem-key-001"))
                .isPresent()
                .get()
                .satisfies(found -> {
                    assertThat(found.getEventType()).isEqualTo("payment.succeeded");
                    assertThat(found.getStatus()).isEqualTo(EventStatus.RECEIVED);
                    assertThat(found.getPayload()).containsEntry("amount", 4999).containsEntry("currency", "USD");
                    assertThat(found.getCreatedAt()).isNotNull();
                });

        DeliveryAttempt attempt = deliveryAttemptRepository.saveAndFlush(new DeliveryAttempt(
                event,
                endpoint,
                1,
                200,
                "{\"received\":true}",
                42L,
                null,
                DeliveryAttemptStatus.SUCCESS
        ));

        assertThat(attempt.getId()).isNotNull();
        List<DeliveryAttempt> attempts = deliveryAttemptRepository.findByEventIdOrderByAttemptNumberAsc(event.getId());
        assertThat(attempts).hasSize(1);
        assertThat(attempts.getFirst())
                .extracting(
                        DeliveryAttempt::getAttemptNumber,
                        DeliveryAttempt::getResponseStatus,
                        DeliveryAttempt::getLatencyMs,
                        DeliveryAttempt::getStatus
                )
                .containsExactly(1, 200, 42L, DeliveryAttemptStatus.SUCCESS);
    }
}
