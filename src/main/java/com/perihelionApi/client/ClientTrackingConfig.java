/*
    AI usage: Client request tracking: Opus 5.5, ~180K tokens
 */
package com.perihelionApi.client;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Registers the client request filter for API paths.
 */
@Configuration
public class ClientTrackingConfig {

    /** Runs right after the CORS filter. */
    private static final int TRACKING_ORDER = Ordered.HIGHEST_PRECEDENCE + 1;

    /**
     * Registers {@link ClientRequestFilter} on /api/*.
     *
     * @param requestService the service that records requests
     * @return the filter registration
     */
    @Bean
    public FilterRegistrationBean<ClientRequestFilter> clientRequestFilter(
            final ClientRequestService requestService) {
        FilterRegistrationBean<ClientRequestFilter> registration =
                new FilterRegistrationBean<>(
                        new ClientRequestFilter(requestService));
        registration.addUrlPatterns("/api/*");
        registration.setOrder(TRACKING_ORDER);
        return registration;
    }
}
