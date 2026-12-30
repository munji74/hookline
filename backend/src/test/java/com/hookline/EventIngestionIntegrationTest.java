package com.hookline;

import com.hookline.repository.EventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class EventIngestionIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EventRepository eventRepository;

    @Test
    void createTenantAndRegisterWebhookEndpoints() throws Exception {
        TenantCredentials creds = createTenant("Acme Commerce", 60);

        assertThat(creds.apiKey()).startsWith("hl_live_");
        assertThat(creds.signingSecret()).startsWith("whsec_");

        mockMvc.perform(post("/api/v1/endpoints")
                        .header("X-API-Key", creds.apiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "url": "https://hooks.acme.example/payments",
                                  "eventTypes": ["payment.succeeded", "payment.failed"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.url").value("https://hooks.acme.example/payments"))
                .andExpect(jsonPath("$.eventTypes", containsInAnyOrder("payment.succeeded", "payment.failed")))
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(get("/api/v1/endpoints")
                        .header("X-API-Key", creds.apiKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].url").value("https://hooks.acme.example/payments"));
    }

    @Test
    void ingestEventPersistsAndIdempotencyKeyReplaysWithoutDuplicateRow() throws Exception {
        TenantCredentials creds = createTenant("Idempotent Merchant", 60);
        String idempotencyKey = "idem-" + UUID.randomUUID();
        String body = """
                {
                  "eventType": "payment.succeeded",
                  "payload": {
                    "orderId": "ord_12345",
                    "amount": 4999,
                    "currency": "USD"
                  }
                }
                """;

        MvcResult firstResult = mockMvc.perform(post("/api/v1/events")
                        .header("X-API-Key", creds.apiKey())
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(header().doesNotExist("X-Idempotent-Replayed"))
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.idempotencyKey").value(idempotencyKey))
                .andExpect(jsonPath("$.eventType").value("payment.succeeded"))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.payload.orderId").value("ord_12345"))
                .andReturn();

        String eventId = objectMapper.readTree(firstResult.getResponse().getContentAsString())
                .get("id").asString();

        // Re-sending the same Idempotency-Key returns 200 OK with X-Idempotent-Replayed: true
        mockMvc.perform(post("/api/v1/events")
                        .header("X-API-Key", creds.apiKey())
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(eventId))
                .andExpect(jsonPath("$.status").value("RECEIVED"));

        // Verify PostgreSQL only contains a single row for this tenant
        assertThat(eventRepository.findByTenantIdOrderByCreatedAtDesc(creds.tenantId())).hasSize(1);

        // Verify GET /api/v1/events and GET /api/v1/events/{id}
        mockMvc.perform(get("/api/v1/events")
                        .header("X-API-Key", creds.apiKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(eventId));

        mockMvc.perform(get("/api/v1/events/{id}", eventId)
                        .header("X-API-Key", creds.apiKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(eventId))
                .andExpect(jsonPath("$.eventType").value("payment.succeeded"));
    }

    @Test
    void exceedingRateLimitReturns429WithRetryAfterHeader() throws Exception {
        TenantCredentials creds = createTenant("Rate Limited Tenant", 2);

        for (int i = 1; i <= 2; i++) {
            mockMvc.perform(post("/api/v1/events")
                            .header("X-API-Key", creds.apiKey())
                            .header("Idempotency-Key", "rl-key-" + i)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "eventType": "payment.created",
                                      "payload": { "seq": %d }
                                    }
                                    """.formatted(i)))
                    .andExpect(status().isAccepted());
        }

        mockMvc.perform(post("/api/v1/events")
                        .header("X-API-Key", creds.apiKey())
                        .header("Idempotency-Key", "rl-key-3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "payment.created",
                                  "payload": { "seq": 3 }
                                }
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string("X-RateLimit-Remaining", "0"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.title").value("Too Many Requests"))
                .andExpect(jsonPath("$.retryAfterSeconds", greaterThanOrEqualTo(1)));
    }

    @Test
    void missingOrInvalidApiKeyReturns401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/events"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"));

        mockMvc.perform(post("/api/v1/events")
                        .header("X-API-Key", "hl_live_invalid_key")
                        .header("Idempotency-Key", "idem-unauth")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "payment.succeeded",
                                  "payload": {}
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"));
    }

    @Test
    void missingIdempotencyKeyReturns400BadRequest() throws Exception {
        TenantCredentials creds = createTenant("Missing Header Tenant", 60);

        mockMvc.perform(post("/api/v1/events")
                        .header("X-API-Key", creds.apiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "payment.succeeded",
                                  "payload": { "amount": 100 }
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Bad Request"));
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

    private record TenantCredentials(UUID tenantId, String apiKey, String signingSecret) {
    }
}
