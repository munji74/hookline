package com.hookline.service;

import com.hookline.api.error.ConflictException;
import com.hookline.api.error.ResourceNotFoundException;
import com.hookline.domain.Event;
import com.hookline.domain.EventStatus;
import com.hookline.domain.Tenant;
import com.hookline.repository.EventRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class EventIngestionService {

    private final EventRepository eventRepository;
    private final IdempotencyService idempotencyService;

    public EventIngestionService(EventRepository eventRepository, IdempotencyService idempotencyService) {
        this.eventRepository = eventRepository;
        this.idempotencyService = idempotencyService;
    }

    public IngestResult ingest(Tenant tenant, String idempotencyKey, String eventType, Map<String, Object> payload) {
        String trimmedKey = idempotencyKey.trim();
        boolean acquired = idempotencyService.tryAcquire(tenant.getId(), trimmedKey);

        if (!acquired) {
            return resolveExistingEvent(tenant, trimmedKey);
        }

        try {
            Event saved = eventRepository.saveAndFlush(new Event(
                    tenant,
                    trimmedKey,
                    eventType.trim(),
                    payload,
                    EventStatus.RECEIVED
            ));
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
