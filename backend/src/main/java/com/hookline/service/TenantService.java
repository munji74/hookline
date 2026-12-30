package com.hookline.service;

import com.hookline.domain.Tenant;
import com.hookline.repository.TenantRepository;
import com.hookline.security.CryptoService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantService {

    private static final int DEFAULT_RATE_LIMIT_PER_MINUTE = 60;

    private final TenantRepository tenantRepository;
    private final CryptoService cryptoService;

    public TenantService(TenantRepository tenantRepository, CryptoService cryptoService) {
        this.tenantRepository = tenantRepository;
        this.cryptoService = cryptoService;
    }

    @Transactional
    public CreatedTenant createTenant(String name, Integer rateLimitPerMinute) {
        String rawApiKey = cryptoService.generateApiKey();
        String rawSigningSecret = cryptoService.generateSigningSecret();

        String apiKeyHash = cryptoService.sha256Hex(rawApiKey);
        String encryptedSigningSecret = cryptoService.encrypt(rawSigningSecret);
        int effectiveRateLimit = rateLimitPerMinute != null ? rateLimitPerMinute : DEFAULT_RATE_LIMIT_PER_MINUTE;

        Tenant tenant = tenantRepository.save(new Tenant(
                name.trim(),
                apiKeyHash,
                encryptedSigningSecret,
                effectiveRateLimit
        ));

        return new CreatedTenant(tenant, rawApiKey, rawSigningSecret);
    }

    public record CreatedTenant(Tenant tenant, String rawApiKey, String rawSigningSecret) {
    }
}
