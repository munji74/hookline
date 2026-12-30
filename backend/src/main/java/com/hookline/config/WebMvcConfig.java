package com.hookline.config;

import com.hookline.security.ApiKeyAuthInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final ApiKeyAuthInterceptor apiKeyAuthInterceptor;
    private final List<String> allowedOrigins;

    public WebMvcConfig(
            ApiKeyAuthInterceptor apiKeyAuthInterceptor,
            @Value("${hookline.cors.allowed-origins:http://localhost:5173}") List<String> allowedOrigins
    ) {
        this.apiKeyAuthInterceptor = apiKeyAuthInterceptor;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/v1/**")
                .allowedOrigins(allowedOrigins.toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("X-API-Key", "Idempotency-Key", "Content-Type", "Accept")
                .exposedHeaders("X-Idempotent-Replayed", "Retry-After", "X-RateLimit-Remaining", "X-RateLimit-Limit")
                .maxAge(3600);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiKeyAuthInterceptor)
                .addPathPatterns("/api/v1/endpoints/**", "/api/v1/events/**");
    }
}
