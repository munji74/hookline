package com.hookline.service;

import com.hookline.api.error.ConflictException;
import com.hookline.api.error.ResourceNotFoundException;
import com.hookline.domain.DeliveryAttempt;
import com.hookline.domain.Event;
import com.hookline.domain.EventStatus;
import com.hookline.domain.Tenant;
import com.hookline.domain.WebhookEndpoint;
import com.hookline.messaging.DeliveryJob;
import com.hookline.messaging.WebhookDeliveryPublisher;
import com.hookline.repository.DeliveryAttemptRepository;
import com.hookline.repository.EventRepository;
import com.hookline.repository.WebhookEndpointRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class EventIngestionService {

    private final EventRepository eventRepository;
    private final WebhookEndpointRepository webhookEndpointRepository;
    private final DeliveryAttemptRepository deliveryAttemptRepository;
    private final IdempotencyService idempotencyService;
    private final WebhookDeliveryPublisher deliveryPublisher;
    private final TransactionTemplate transactionTemplate;

    public EventIngestionService(
            EventRepository eventRepository,
            WebhookEndpointRepository webhookEndpointRepository,
            DeliveryAttemptRepository deliveryAttemptRepository,
            IdempotencyService idempotencyService,
            WebhookDeliveryPublisher deliveryPublisher,
            TransactionTemplate transactionTemplate
    ) {
        this.eventRepository = eventRepository;
        this.webhookEndpointRepository = webhookEndpointRepository;
        this.deliveryAttemptRepository = deliveryAttemptRepository;
        this.idempotencyService = idempotencyService;
        this.deliveryPublisher = deliveryPublisher;
        this.transactionTemplate = transactionTemplate;
    }

    public IngestResult ingest(Tenant tenant, String idempotencyKey, String eventType, Map<String, Object> payload) {
        String trimmedKey = idempotencyKey.trim();
        String trimmedEventType = eventType.trim();
        boolean acquired = idempotencyService.tryAcquire(tenant.getId(), trimmedKey);

        if (!acquired) {
            return resolveExistingEvent(tenant, trimmedKey);
        }

        try {
            Event saved = transactionTemplate.execute(tx -> {
                Event event = eventRepository.saveAndFlush(new Event(
                        tenant,
                        trimmedKey,
                        trimmedEventType,
                        payload,
                        EventStatus.RECEIVED
                ));

                List<WebhookEndpoint> matchingEndpoints = findMatchingEndpoints(tenant.getId(), trimmedEventType);
                if (!matchingEndpoints.isEmpty()) {
                    event.setStatus(EventStatus.QUEUED);
                    event = eventRepository.saveAndFlush(event);
                    scheduleDeliveryAfterCommit(event.getId(), tenant.getId(), matchingEndpoints);
                }

                return event;
            });

            idempotencyService.storeEventId(tenant.getId(), trimmedKey, saved.getId());
            return new IngestResult(saved, false);
        } catch (DataIntegrityViolationException ex) {
            // Redis entry may have expired after 24h while PostgreSQL still enforces uniqueness.
            Event existing = eventRepository.findByTenantIdAndIdempotencyKey(tenant.getId(), trimmedKey)
                    .orElseThrow(() -> ex);
            idempotencyService.storeEventId(tenant.getId(), trimmedKey, existing.getId());
            return new IngestResult(existing, true);
        } catch (RuntimeException ex) {
            idempotencyService.release(tenant.getId(), trimmedKey);
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public List<Event> listEvents(Tenant tenant) {
        return eventRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
    }

    @Transactional(readOnly = true)
    public Event getEvent(Tenant tenant, UUID eventId) {
        return eventRepository.findByIdAndTenantId(eventId, tenant.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Event not found: " + eventId));
    }

    @Transactional(readOnly = true)
    public List<DeliveryAttempt> listAttempts(Tenant tenant, UUID eventId) {
        getEvent(tenant, eventId);
        return deliveryAttemptRepository.findByEventIdOrderByCreatedAtAscAttemptNumberAsc(eventId);
    }

    @Transactional
    public Event replayEvent(Tenant tenant, UUID eventId) {
        Event event = eventRepository.findByIdAndTenantId(eventId, tenant.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Event not found: " + eventId));

        if (event.getStatus() == EventStatus.DELIVERED || event.getStatus() == EventStatus.QUEUED) {
            throw new ConflictException("Event with status " + event.getStatus() + " cannot be replayed");
        }
        if (event.getStatus() != EventStatus.DLQ && event.getStatus() != EventStatus.FAILED) {
            throw new ConflictException("Only events in DLQ or FAILED status can be replayed");
        }

        List<WebhookEndpoint> matchingEndpoints = findMatchingEndpoints(tenant.getId(), event.getEventType());
        if (matchingEndpoints.isEmpty()) {
            throw new ConflictException("No active webhook endpoints subscribed to event type: " + event.getEventType());
        }

        event.setStatus(EventStatus.QUEUED);
        Event saved = eventRepository.saveAndFlush(event);
        scheduleDeliveryAfterCommit(saved.getId(), tenant.getId(), matchingEndpoints);
        return saved;
    }

    private List<WebhookEndpoint> findMatchingEndpoints(UUID tenantId, String eventType) {
        return webhookEndpointRepository.findByTenantIdAndActiveTrue(tenantId).stream()
                .filter(ep -> ep.getEventTypes().contains("*") || ep.getEventTypes().contains(eventType))
                .toList();
    }

    private void scheduleDeliveryAfterCommit(UUID eventId, UUID tenantId, List<WebhookEndpoint> endpoints) {
        List<DeliveryJob> jobs = endpoints.stream()
                .map(ep -> new DeliveryJob(eventId, ep.getId(), tenantId, 1))
                .toList();

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (DeliveryJob job : jobs) {
                    deliveryPublisher.publishDelivery(job);
                }
            }
        });
    }

    private IngestResult resolveExistingEvent(Tenant tenant, String idempotencyKey) {
        Optional<String> cached = idempotencyService.getValue(tenant.getId(), idempotencyKey);

        if (cached.isPresent() && !IdempotencyService.PENDING_MARKER.equals(cached.get())) {
            UUID existingId = UUID.fromString(cached.get());
            Optional<Event> byId = eventRepository.findByIdAndTenantId(existingId, tenant.getId());
            if (byId.isPresent()) {
                return new IngestResult(byId.get(), true);
            }
        }

        return eventRepository.findByTenantIdAndIdempotencyKey(tenant.getId(), idempotencyKey)
                .map(event -> {
                    idempotencyService.storeEventId(tenant.getId(), idempotencyKey, event.getId());
                    return new IngestResult(event, true);
                })
                .orElseThrow(() -> new ConflictException(
                        "A request with Idempotency-Key '" + idempotencyKey + "' is currently being processed"
                ));
    }

    public record IngestResult(Event event, boolean replayed) {
    }
}
