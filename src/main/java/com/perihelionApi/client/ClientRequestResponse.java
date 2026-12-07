/*
    AI usage: Client request tracking: Opus 5.5, ~180K tokens
 */
package com.perihelionApi.client;

import java.time.Instant;

/**
 * One logged request as returned to its client.
 *
 * @param id         the log entry id
 * @param method     the HTTP method
 * @param path       the request path
 * @param status     the HTTP status returned
 * @param occurredAt when the request finished
 */
public record ClientRequestResponse(Long id, String method, String path,
        Integer status, Instant occurredAt) {

    /**
     * Maps an entity to a response.
     *
     * @param request the logged request
     * @return the response
     */
    public static ClientRequestResponse from(final ClientRequest request) {
        return new ClientRequestResponse(request.getId(),
                request.getMethod(), request.getPath(), request.getStatus(),
                request.getOccurredAt());
    }
}
