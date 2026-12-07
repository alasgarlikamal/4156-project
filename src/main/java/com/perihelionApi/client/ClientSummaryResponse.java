/*
    AI usage: Client request tracking: Opus 5.5, ~180K tokens
 */
package com.perihelionApi.client;

import java.time.Instant;

/**
 * Activity totals for one client instance.
 *
 * @param clientId           the client instance id
 * @param totalRequests      every logged request from this client
 * @param successfulRequests requests that returned a 2xx status
 * @param firstSeen          the earliest request, or null if none
 * @param lastSeen           the latest request, or null if none
 */
public record ClientSummaryResponse(String clientId, long totalRequests,
        long successfulRequests, Instant firstSeen, Instant lastSeen) {
}
