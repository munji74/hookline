package com.hookline.api;

import com.hookline.api.dto.DeliveryAttemptResponse;
import com.hookline.api.dto.EventResponse;
import com.hookline.api.dto.IngestEventRequest;
import com.hookline.api.error.BadRequestException;
import com.hookline.domain.Event;
import com.hookline.domain.Tenant;
import com.hookline.security.ApiKeyAuthInterceptor;
import com.hookline.service.EventIngestionService;
import com.hookline.service.RateLimiterService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/events")
public class EventController {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    public static final String IDEMPOTENT_REPLAYED_HEADER = "X-Idempotent-Replayed";

    private final EventIngestionService eventIngestionService;
    private final RateLimiterService rateLimiterService;

    public EventController(EventIngestionService eventIngestionService, RateLimiterService rateLimiterService) {
        this.eventIngestionService = eventIngestionService;
        this.rateLimiterService = rateLimiterService;
    }

    @PostMapping
    public ResponseEntity<EventResponse> ingestEvent(
            @RequestAttribute(ApiKeyAuthInterceptor.AUTHENTICATED_TENANT_ATTR) Tenant tenant,
            @RequestHeader(value = IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody IngestEventRequest request
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BadRequestException("Idempotency-Key header is required and must not be blank");
        }

        RateLimiterService.RateLimitResult rateLimit = rateLimiterService.checkAndConsume(tenant);

        EventIngestionService.IngestResult result = eventIngestionService.ingest(
                tenant,
                idempotencyKey,
                request.eventType(),
                request.payload()
        );

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-RateLimit-Limit", String.valueOf(rateLimit.limit()));
        headers.set("X-RateLimit-Remaining", String.valueOf(rateLimit.remaining()));

        if (result.replayed()) {
            headers.set(IDEMPOTENT_REPLAYED_HEADER, "true");
            return ResponseEntity.ok()
                    .headers(headers)
                    .body(EventResponse.from(result.event()));
        }

        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .headers(headers)
                .body(EventResponse.from(result.event()));
    }

    @GetMapping
    public ResponseEntity<List<EventResponse>> listEvents(
            @RequestAttribute(ApiKeyAuthInterceptor.AUTHENTICATED_TENANT_ATTR) Tenant tenant
    ) {
        List<EventResponse> events = eventIngestionService.listEvents(tenant).stream()
                .map(EventResponse::from)
                .toList();
        return ResponseEntity.ok(events);
    }

    @GetMapping("/{id}")
    public ResponseEntity<EventResponse> getEvent(
            @RequestAttribute(ApiKeyAuthInterceptor.AUTHENTICATED_TENANT_ATTR) Tenant tenant,
            @PathVariable UUID id
    ) {
        Event event = eventIngestionService.getEvent(tenant, id);
        return ResponseEntity.ok(EventResponse.from(event));
    }

    @GetMapping("/{id}/attempts")
    public ResponseEntity<List<DeliveryAttemptResponse>> listAttempts(
            @RequestAttribute(ApiKeyAuthInterceptor.AUTHENTICATED_TENANT_ATTR) Tenant tenant,
            @PathVariable UUID id
    ) {
        List<DeliveryAttemptResponse> attempts = eventIngestionService.listAttempts(tenant, id).stream()
                .map(DeliveryAttemptResponse::from)
                .toList();
        return ResponseEntity.ok(attempts);
    }

    @PostMapping("/{id}/replay")
    public ResponseEntity<EventResponse> replayEvent(
            @RequestAttribute(ApiKeyAuthInterceptor.AUTHENTICATED_TENANT_ATTR) Tenant tenant,
            @PathVariable UUID id
    ) {
        Event replayed = eventIngestionService.replayEvent(tenant, id);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(EventResponse.from(replayed));
    }
}
