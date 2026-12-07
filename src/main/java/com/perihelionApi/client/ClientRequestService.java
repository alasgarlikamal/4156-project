/*
    AI usage: Client request tracking: Opus 5.5, ~180K tokens
 */
package com.perihelionApi.client;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.perihelionApi.common.BadRequestException;

/**
 * Records API requests per client instance and reports on them.
 */
@Service
@Transactional
public class ClientRequestService {

    /** Header a client instance uses to identify itself. */
    public static final String CLIENT_ID_HEADER = "X-Client-Id";

    /** Largest number of log entries returned at once. */
    public static final int MAX_LIMIT = 500;

    /** Longest stored path; longer paths are truncated. */
    private static final int MAX_PATH_LENGTH = 255;

    /** Lowest successful HTTP status. */
    private static final int SUCCESS_LOW = 200;

    /** Highest successful HTTP status. */
    private static final int SUCCESS_HIGH = 299;

    /** Persistence for logged requests. */
    private final ClientRequestRepository repository;

    /**
     * Creates the service.
     *
     * @param repository the request log repository
     */
    public ClientRequestService(final ClientRequestRepository repository) {
        this.repository = repository;
    }

    /**
     * Reports whether a header value is a valid client id.
     *
     * @param value the header value
     * @return true if the value parses as a UUID
     */
    public static boolean isValidClientId(final String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            UUID.fromString(value.trim());
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    /**
     * Normalizes a required client id header.
     *
     * @param value the header value
     * @return the lower-case UUID text
     * @throws BadRequestException if the value is missing or not a UUID
     */
    public static String requireClientId(final String value) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException(
                    CLIENT_ID_HEADER + " header is required");
        }
        if (!isValidClientId(value)) {
            throw new BadRequestException(
                    "Invalid " + CLIENT_ID_HEADER + " header");
        }
        return UUID.fromString(value.trim()).toString();
    }

    /**
     * Records one finished request.
     *
     * @param clientId the normalized client id, or null
     * @param method   the HTTP method
     * @param path     the request path
     * @param status   the response status
     */
    public void record(final String clientId, final String method,
            final String path, final int status) {
        ClientRequest request = new ClientRequest();
        request.setClientId(clientId);
        request.setMethod(method);
        String stored = path;
        if (stored.length() > MAX_PATH_LENGTH) {
            stored = stored.substring(0, MAX_PATH_LENGTH);
        }
        request.setPath(stored);
        request.setStatus(status);
        request.setOccurredAt(Instant.now());
        repository.save(request);
    }

    /**
     * Returns a client's most recent requests.
     *
     * @param clientId the normalized client id
     * @param limit    how many entries to return, clamped to 1..500
     * @return the requests, newest first
     */
    @Transactional(readOnly = true)
    public List<ClientRequestResponse> recent(final String clientId,
            final int limit) {
        int size = Math.max(1, Math.min(limit, MAX_LIMIT));
        return repository.findByClientIdOrderByOccurredAtDescIdDesc(
                clientId, PageRequest.of(0, size)).stream()
                .map(ClientRequestResponse::from).toList();
    }

    /**
     * Returns a client's activity totals.
     *
     * @param clientId the normalized client id
     * @return the summary
     */
    @Transactional(readOnly = true)
    public ClientSummaryResponse summary(final String clientId) {
        return new ClientSummaryResponse(clientId,
                repository.countByClientId(clientId),
                repository.countByClientIdAndStatusBetween(clientId,
                        SUCCESS_LOW, SUCCESS_HIGH),
                repository.findFirstSeen(clientId),
                repository.findLastSeen(clientId));
    }
}
