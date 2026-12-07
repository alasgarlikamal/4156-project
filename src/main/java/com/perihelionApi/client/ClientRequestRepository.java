/*
    AI usage: Client request tracking: Opus 5.5, ~180K tokens
 */
package com.perihelionApi.client;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * Spring Data repository for {@link ClientRequest} rows.
 */
public interface ClientRequestRepository
        extends JpaRepository<ClientRequest, Long> {

    /**
     * Returns a client's requests, newest first.
     *
     * @param clientId the client id
     * @param pageable the page to return
     * @return the matching requests
     */
    List<ClientRequest> findByClientIdOrderByOccurredAtDescIdDesc(
            String clientId, Pageable pageable);

    /**
     * Counts a client's requests.
     *
     * @param clientId the client id
     * @return the number of requests
     */
    long countByClientId(String clientId);

    /**
     * Counts a client's requests whose status falls in a range.
     *
     * @param clientId the client id
     * @param low      the lowest status, inclusive
     * @param high     the highest status, inclusive
     * @return the number of matching requests
     */
    long countByClientIdAndStatusBetween(String clientId, Integer low,
            Integer high);

    /**
     * Returns when a client was first seen.
     *
     * @param clientId the client id
     * @return the earliest timestamp, or null if the client is unknown
     */
    @Query("select min(r.occurredAt) from ClientRequest r"
            + " where r.clientId = :clientId")
    Instant findFirstSeen(String clientId);

    /**
     * Returns when a client was last seen.
     *
     * @param clientId the client id
     * @return the latest timestamp, or null if the client is unknown
     */
    @Query("select max(r.occurredAt) from ClientRequest r"
            + " where r.clientId = :clientId")
    Instant findLastSeen(String clientId);
}
