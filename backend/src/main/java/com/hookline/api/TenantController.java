package com.hookline.api;

import com.hookline.api.dto.CreateTenantRequest;
import com.hookline.api.dto.CreateTenantResponse;
import com.hookline.service.TenantService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tenants")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    public ResponseEntity<CreateTenantResponse> createTenant(@Valid @RequestBody CreateTenantRequest request) {
        TenantService.CreatedTenant created = tenantService.createTenant(
                request.name(),
                request.rateLimitPerMinute()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(CreateTenantResponse.from(created));
    }
}
