/*
    AI usage: Client request service unit tests: Fable 5.2, token count
    unavailable
 */
package com.perihelionApi.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import com.perihelionApi.common.BadRequestException;

/**
 * Unit tests for {@link ClientRequestService}; together they are its class
 * test. The repository is a Mockito mock.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Client id: V1 a UUID as 8-4-4-4-12 hexadecimal digits; V2 the same
 *     with spaces around it (both valid); V3 null; V4 blank; V5 one
 *     character short; V6 one character long; V7 not hexadecimal; V8
 *     groups of the wrong length (all invalid).</li>
 * <li>Path length: P1 below 255; P2 255, on the limit (both stored whole);
 *     P3 256, just over it (cut to 255).</li>
 * <li>Recorded client id: C1 present; C2 absent.</li>
 * <li>Limit: L1 below 1 (raised to 1); L2 1; L3 inside the range; L4 500,
 *     on the limit; L5 above 500 (cut to 500).</li>
 * <li>Stored requests of the client: S1 some; S2 none.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ClientRequestService")
class ClientRequestServiceTest {

    private static final String CLIENT =
            "3f2b8c1e-7a4d-4e9b-9c0f-1a2b3c4d5e6f";

    @Mock
    private ClientRequestRepository repository;

    @InjectMocks
    private ClientRequestService service;

    @ParameterizedTest(name = "accepts [{0}]")
    @DisplayName("V1 V2: a UUID in its 36-character form is a client id")
    @ValueSource(strings = {
        "3f2b8c1e-7a4d-4e9b-9c0f-1a2b3c4d5e6f",
        "3F2B8C1E-7A4D-4E9B-9C0F-1A2B3C4D5E6F",
        "00000000-0000-0000-0000-000000000000",
        "  3f2b8c1e-7a4d-4e9b-9c0f-1a2b3c4d5e6f\t"})
    void acceptsCanonicalUuids(final String value) {
        assertTrue(ClientRequestService.isValidClientId(value));
    }

    @ParameterizedTest(name = "rejects [{0}]")
    @DisplayName("V3 V4 V5 V6 V7 V8: anything else is not a client id")
    @NullSource
    @ValueSource(strings = {
        "",
        "   ",
        "3f2b8c1e-7a4d-4e9b-9c0f-1a2b3c4d5e6",
        "3f2b8c1e-7a4d-4e9b-9c0f-1a2b3c4d5e6f0",
        "3f2b8c1e-7a4d-4e9b-9c0f-1a2b3c4d5e6g",
        "3f2b8c1e7a4d4e9b9c0f1a2b3c4d5e6f",
        "1-1-1-1-1",
        "3f2b8c1e7-a4d-4e9b-9c0f-1a2b3c4d5e6f",
        "not-a-uuid"})
    void rejectsEverythingElse(final String value) {
        assertFalse(ClientRequestService.isValidClientId(value));
    }

    @Test
    @DisplayName("V1 V2: a required client id is trimmed and returned in "
            + "lower case")
    void requireClientIdNormalizesTheValue() {
        assertEquals(CLIENT, ClientRequestService.requireClientId(CLIENT));
        assertEquals(CLIENT, ClientRequestService.requireClientId(
                " 3F2B8C1E-7A4D-4E9B-9C0F-1A2B3C4D5E6F "));
    }

    @ParameterizedTest(name = "missing [{0}]")
    @DisplayName("V3 V4: a missing client id is reported as required")
    @NullSource
    @ValueSource(strings = {"", "   "})
    void requireClientIdRejectsAMissingValue(final String value) {
        BadRequestException error = assertThrows(BadRequestException.class,
                () -> ClientRequestService.requireClientId(value));

        assertEquals("X-Client-Id header is required", error.getMessage());
    }

    @ParameterizedTest(name = "invalid [{0}]")
    @DisplayName("V5 V6 V7 V8: a malformed client id is reported as invalid")
    @ValueSource(strings = {
        "3f2b8c1e-7a4d-4e9b-9c0f-1a2b3c4d5e6",
        "3f2b8c1e-7a4d-4e9b-9c0f-1a2b3c4d5e6f0",
        "3f2b8c1e-7a4d-4e9b-9c0f-1a2b3c4d5e6g",
        "1-1-1-1-1"})
    void requireClientIdRejectsAMalformedValue(final String value) {
        BadRequestException error = assertThrows(BadRequestException.class,
                () -> ClientRequestService.requireClientId(value));

        assertEquals("Invalid X-Client-Id header", error.getMessage());
    }

    @Test
    @DisplayName("C1 P1: record stores the client, method, path, status and "
            + "the current time")
    void recordStoresTheRequest() {
        Instant before = Instant.now();

        service.record(CLIENT, "POST", "/api/courses", 201);

        ClientRequest saved = savedRequest();
        assertEquals(CLIENT, saved.getClientId());
        assertEquals("POST", saved.getMethod());
        assertEquals("/api/courses", saved.getPath());
        assertEquals(201, saved.getStatus());
        assertFalse(saved.getOccurredAt().isBefore(before));
        assertFalse(saved.getOccurredAt().isAfter(Instant.now()));
    }

    @Test
    @DisplayName("C2: a request without a client id is stored without one")
    void recordStoresARequestWithoutAClient() {
        service.record(null, "GET", "/api/courses", 200);

        assertNull(savedRequest().getClientId());
    }

    @ParameterizedTest(name = "a path of {0} characters is stored as {1}")
    @DisplayName("P1 P2 P3: a path is stored whole up to 255 characters and "
            + "cut above that")
    @CsvSource({"254, 254", "255, 255", "256, 255", "2000, 255"})
    void recordCutsLongPaths(final int length, final int stored) {
        String path = "/api/" + "a".repeat(length - "/api/".length());

        service.record(CLIENT, "GET", path, 200);

        String saved = savedRequest().getPath();
        assertEquals(stored, saved.length());
        assertEquals(path.substring(0, stored), saved);
    }

    @ParameterizedTest(name = "a limit of {0} reads {1}")
    @DisplayName("L1 L2 L3 L4 L5: recent keeps the limit between 1 and 500")
    @CsvSource({"-5, 1", "0, 1", "1, 1", "2, 2", "50, 50", "499, 499",
        "500, 500", "501, 500", "2147483647, 500"})
    void recentClampsTheLimit(final int limit, final int size) {
        when(repository.findByClientIdOrderByOccurredAtDescIdDesc(CLIENT,
                PageRequest.of(0, size))).thenReturn(List.of());

        assertEquals(List.of(), service.recent(CLIENT, limit));

        verify(repository).findByClientIdOrderByOccurredAtDescIdDesc(CLIENT,
                PageRequest.of(0, size));
    }

    @Test
    @DisplayName("S1 L3: recent returns the stored requests in the "
            + "repository's order, without the client id")
    void recentMapsTheStoredRequests() {
        Instant later = Instant.parse("2026-11-02T10:00:00Z");
        Instant earlier = Instant.parse("2026-11-01T10:00:00Z");
        when(repository.findByClientIdOrderByOccurredAtDescIdDesc(CLIENT,
                PageRequest.of(0, 20))).thenReturn(List.of(
                        request(8L, "DELETE", "/api/courses/1", 204, later),
                        request(7L, "GET", "/api/courses", 200, earlier)));

        List<ClientRequestResponse> recent = service.recent(CLIENT, 20);

        assertEquals(List.of(
                new ClientRequestResponse(8L, "DELETE", "/api/courses/1", 204,
                        later),
                new ClientRequestResponse(7L, "GET", "/api/courses", 200,
                        earlier)),
                recent);
    }

    @Test
    @DisplayName("S1: summary counts all requests and those with a status "
            + "from 200 to 299")
    void summaryReportsTotalsAndTimes() {
        Instant first = Instant.parse("2026-11-01T10:00:00Z");
        Instant last = Instant.parse("2026-11-02T10:00:00Z");
        when(repository.countByClientId(CLIENT)).thenReturn(5L);
        when(repository.countByClientIdAndStatusBetween(CLIENT, 200, 299))
                .thenReturn(3L);
        when(repository.findFirstSeen(CLIENT)).thenReturn(first);
        when(repository.findLastSeen(CLIENT)).thenReturn(last);

        assertEquals(new ClientSummaryResponse(CLIENT, 5L, 3L, first, last),
                service.summary(CLIENT));
    }

    @Test
    @DisplayName("S2: a client with no requests has zero totals and no times")
    void summaryOfAnUnknownClient() {
        when(repository.countByClientId(CLIENT)).thenReturn(0L);
        when(repository.countByClientIdAndStatusBetween(CLIENT, 200, 299))
                .thenReturn(0L);
        when(repository.findFirstSeen(CLIENT)).thenReturn(null);
        when(repository.findLastSeen(CLIENT)).thenReturn(null);

        assertEquals(new ClientSummaryResponse(CLIENT, 0L, 0L, null, null),
                service.summary(CLIENT));
    }

    private ClientRequest savedRequest() {
        ArgumentCaptor<ClientRequest> saved =
                ArgumentCaptor.forClass(ClientRequest.class);
        verify(repository).save(saved.capture());
        return saved.getValue();
    }

    private static ClientRequest request(final Long id, final String method,
            final String path, final int status, final Instant occurredAt) {
        ClientRequest request = new ClientRequest();
        request.setId(id);
        request.setClientId(CLIENT);
        request.setMethod(method);
        request.setPath(path);
        request.setStatus(status);
        request.setOccurredAt(occurredAt);
        return request;
    }
}
