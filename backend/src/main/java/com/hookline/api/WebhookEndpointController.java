package com.hookline.api;

import com.hookline.api.dto.CreateEndpointRequest;
import com.hookline.api.dto.EndpointResponse;
import com.hookline.domain.Tenant;
import com.hookline.domain.WebhookEndpoint;
import com.hookline.security.ApiKeyAuthInterceptor;
import com.hookline.service.WebhookEndpointService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/endpoints")
public class WebhookEndpointController {

    private final WebhookEndpointService webhookEndpointService;

    public WebhookEndpointController(WebhookEndpointService webhookEndpointService) {
        this.webhookEndpointService = webhookEndpointService;
    }

    @PostMapping
    public ResponseEntity<EndpointResponse> createEndpoint(
            @RequestAttribute(ApiKeyAuthInterceptor.AUTHENTICATED_TENANT_ATTR) Tenant tenant,
            @Valid @RequestBody CreateEndpointRequest request
    ) {
        WebhookEndpoint endpoint = webhookEndpointService.createEndpoint(
                tenant,
                request.url(),
                request.eventTypes()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(EndpointResponse.from(endpoint));
    }

    @GetMapping
    public ResponseEntity<List<EndpointResponse>> listEndpoints(
            @RequestAttribute(ApiKeyAuthInterceptor.AUTHENTICATED_TENANT_ATTR) Tenant tenant
    ) {
        List<EndpointResponse> endpoints = webhookEndpointService.listEndpoints(tenant).stream()
                .map(EndpointResponse::from)
                .toList();
        return ResponseEntity.ok(endpoints);
    }
}
