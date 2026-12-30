package com.hookline.service;

import com.hookline.domain.Tenant;
import com.hookline.domain.WebhookEndpoint;
import com.hookline.repository.WebhookEndpointRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class WebhookEndpointService {

    private final WebhookEndpointRepository webhookEndpointRepository;

    public WebhookEndpointService(WebhookEndpointRepository webhookEndpointRepository) {
        this.webhookEndpointRepository = webhookEndpointRepository;
    }

    @Transactional
    public WebhookEndpoint createEndpoint(Tenant tenant, String url, List<String> eventTypes) {
        List<String> normalizedTypes = eventTypes.stream()
                .map(String::trim)
                .distinct()
                .toList();
        return webhookEndpointRepository.save(new WebhookEndpoint(tenant, url.trim(), normalizedTypes));
    }

    @Transactional(readOnly = true)
    public List<WebhookEndpoint> listEndpoints(Tenant tenant) {
        return webhookEndpointRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
    }
}
