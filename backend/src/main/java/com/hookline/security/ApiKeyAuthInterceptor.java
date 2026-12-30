package com.hookline.security;

import com.hookline.api.error.UnauthorizedException;
import com.hookline.domain.Tenant;
import com.hookline.repository.TenantRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class ApiKeyAuthInterceptor implements HandlerInterceptor {

    public static final String API_KEY_HEADER = "X-API-Key";
    public static final String AUTHENTICATED_TENANT_ATTR = "hookline.authenticatedTenant";

    private final TenantRepository tenantRepository;
    private final CryptoService cryptoService;

    public ApiKeyAuthInterceptor(TenantRepository tenantRepository, CryptoService cryptoService) {
        this.tenantRepository = tenantRepository;
        this.cryptoService = cryptoService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String apiKey = request.getHeader(API_KEY_HEADER);
        if (apiKey == null || apiKey.isBlank()) {
            throw new UnauthorizedException("Missing X-API-Key header");
        }

        String apiKeyHash = cryptoService.sha256Hex(apiKey.trim());
        Tenant tenant = tenantRepository.findByApiKeyHash(apiKeyHash)
                .filter(Tenant::isActive)
                .orElseThrow(() -> new UnauthorizedException("Invalid or inactive API key"));

        request.setAttribute(AUTHENTICATED_TENANT_ATTR, tenant);
        return true;
    }
}
