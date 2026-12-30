package com.hookline.repository;

import com.hookline.domain.WebhookEndpoint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WebhookEndpointRepository extends JpaRepository<WebhookEndpoint, UUID> {

    List<WebhookEndpoint> findByTenantIdAndActiveTrue(UUID tenantId);

    List<WebhookEndpoint> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
