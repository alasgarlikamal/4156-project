/*
    AI usage: Web client CORS support: Opus 5.5, ~60K tokens
 */
package com.perihelionApi.client;

import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * Lets browser clients served from another origin call the API.
 */
@Configuration
public class CorsConfig {

    /**
     * Registers a CORS filter on /api/* ahead of every other filter, so
     * that even early error responses carry CORS headers.
     *
     * @param allowedOrigins comma-separated origin patterns, such as
     *                       {@code *} or {@code https://*.example.com}
     * @return the filter registration
     */
    @Bean
    public FilterRegistrationBean<CorsFilter> corsFilter(
            @Value("${perihelion.cors.allowed-origins:*}")
            final String allowedOrigins) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOriginPatterns(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).filter(origin -> !origin.isEmpty())
                .toList());
        cors.setAllowedMethods(
                List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of(HttpHeaders.CONTENT_TYPE,
                ClientRequestService.CLIENT_ID_HEADER));
        cors.setExposedHeaders(List.of(HttpHeaders.CONTENT_DISPOSITION));
        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        FilterRegistrationBean<CorsFilter> registration =
                new FilterRegistrationBean<>(new CorsFilter(source));
        registration.addUrlPatterns("/api/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
