package com.hookline.repository;

import com.hookline.domain.Event;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventRepository extends JpaRepository<Event, UUID> {

    Optional<Event> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);

    List<Event> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    Optional<Event> findByIdAndTenantId(UUID id, UUID tenantId);
}
