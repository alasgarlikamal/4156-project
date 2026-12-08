/*
    AI usage: Client request tracking tests: Opus 5.5, ~180K tokens
    AI usage: Static analysis regression tests: Fable 5.2,
    token count unavailable
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.client;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.net.URI;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.perihelionApi.ApiTestSupport;

/**
 * API tests for the X-Client-Id header on every /api path,
 * {@code GET /api/clients/me/requests} and
 * {@code GET /api/clients/me/summary}. The whole application runs with
 * nothing mocked. Reuse: the cases of {@link ClientControllerTest},
 * {@link ClientRequestFilterTest} and {@link ClientRequestServiceTest} are
 * repeated with the real service, repository and SQLite.
 *
 * <p>Multiple clients: {@link #eachClientSeesOnlyItsOwnRequests} tells
 * several client instances apart.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>X-Client-Id header on any /api path: H1 a UUID; H2 absent (both
 *     valid); H3 not a UUID (invalid).</li>
 * <li>How the path of an API request is written: P1 plainly; P2 with a
 *     ";" parameter or a percent-encoded letter (both valid).</li>
 * <li>X-Client-Id header on the two /api/clients/me endpoints: C1 a UUID
 *     (valid); C2 absent (invalid).</li>
 * <li>Stored requests of the caller: S1 none; S2 one or more; S3 requests
 *     of another client in the same log (all valid).</li>
 * <li>Status of a stored request: T1 2xx; T2 any other (both valid).</li>
 * <li>Length of the path of a stored request: N1 up to 255 characters
 *     (valid).</li>
 * <li>limit: L1 absent; L2 inside 1 to 500; L3 1, on the lower limit; L4 zero
 *     or negative, below it; L5 500, on the upper limit, and 499, just below;
 *     L6 501, just above (all valid); L7 not a number (invalid).</li>
 * </ul>
 */
@DisplayName("X-Client-Id header and GET /api/clients/me")
class ClientApiTest extends ApiTestSupport {

    private static final String HEADER = "X-Client-Id";

    private static final String[] DISGUISED_PATHS =
            {"/api;x=1/courses", "/%61pi/courses"};

    @Test
    @DisplayName("H1 P1 C1 S2 S3 T1 T2 N1 L1: two clients each read "
            + "back only their own requests")
    void eachClientSeesOnlyItsOwnRequests() throws Exception {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();

        mvc().perform(post("/api/courses").header(HEADER, alice)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseJson(unique("Alice"), null,
                                LocalDate.of(2026, 9, 1),
                                LocalDate.of(2026, 12, 20))))
                .andExpect(status().isCreated());
        mvc().perform(get("/api/courses/" + UNKNOWN_ID).header(HEADER, alice))
                .andExpect(status().isNotFound());
        mvc().perform(get("/api/enrollments").header(HEADER, bob))
                .andExpect(status().isOk());

        mvc().perform(get("/api/clients/me/summary").header(HEADER, alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientId").value(alice))
                .andExpect(jsonPath("$.totalRequests").value(2))
                .andExpect(jsonPath("$.successfulRequests").value(1))
                .andExpect(jsonPath("$.firstSeen").isNotEmpty())
                .andExpect(jsonPath("$.lastSeen").isNotEmpty());

        mvc().perform(get("/api/clients/me/requests").header(HEADER, alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].path")
                        .value("/api/clients/me/summary"))
                .andExpect(jsonPath("$[1].status").value(404))
                .andExpect(jsonPath("$[2].method").value("POST"))
                .andExpect(jsonPath("$[*].path",
                        not(hasItem("/api/enrollments"))));

        mvc().perform(get("/api/clients/me/requests").header(HEADER, bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].path").value("/api/enrollments"));
    }

    @Test
    @DisplayName("C1 S2 L2: limit 2 returns 2 of the client's 3 entries")
    void limitCapsNumberOfEntries() throws Exception {
        String client = UUID.randomUUID().toString();
        for (int i = 0; i < 3; i++) {
            mvc().perform(get("/api/courses").header(HEADER, client))
                    .andExpect(status().isOk());
        }

        mvc().perform(get("/api/clients/me/requests").param("limit", "2")
                        .header(HEADER, client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].path",
                        everyItem(is("/api/courses"))));
    }

    @Test
    @DisplayName("C1 S1: a client id with no requests has zero totals")
    void unknownClientHasEmptySummary() throws Exception {
        String client = UUID.randomUUID().toString();

        mvc().perform(get("/api/clients/me/summary").header(HEADER, client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRequests").value(0))
                .andExpect(jsonPath("$.firstSeen").doesNotExist());
    }

    @Test
    @DisplayName("H3 P1: a non-UUID header returns 400 on /api/courses")
    void malformedHeaderIsRejectedOnAnyApiPath() throws Exception {
        mvc().perform(get("/api/courses").header(HEADER, "nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid X-Client-Id header"));
    }

    // Finding AI-3 of the static analysis after run: the filter looked at
    // the raw URI, so a path that still reaches the API, with a ";"
    // parameter or a percent-encoded letter, skipped the header check and
    // the request log.
    @Test
    @DisplayName("H3 P2: a non-UUID header returns 400 on "
            + "/api;x=1/courses and /%61pi/courses")
    void malformedHeaderIsRejectedOnDisguisedApiPaths() throws Exception {
        for (String uri : DISGUISED_PATHS) {
            mvc().perform(get(URI.create(uri)).header(HEADER, "nope"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Invalid X-Client-Id header"));
        }
    }

    @Test
    @DisplayName("H1 P2 C1 S2: requests on /api;x=1/courses and "
            + "/%61pi/courses are logged")
    void requestsOnDisguisedApiPathsAreLogged() throws Exception {
        String client = UUID.randomUUID().toString();
        for (String uri : DISGUISED_PATHS) {
            mvc().perform(get(URI.create(uri)).header(HEADER, client))
                    .andExpect(status().isOk());
        }

        mvc().perform(get("/api/clients/me/summary").header(HEADER, client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRequests").value(2));
    }

    @Test
    @DisplayName("H2 C2: without the header /api/courses returns 200 and "
            + "the summary returns 400")
    void missingHeaderIsStillAllowedOnCatalogEndpoints() throws Exception {
        mvc().perform(get("/api/courses")).andExpect(status().isOk());

        mvc().perform(get("/api/clients/me/summary"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("L3 L4: limits 1, 0 and -1 each return one entry")
    void limitBelowOneReturnsOneEntry() throws Exception {
        String client = UUID.randomUUID().toString();
        for (int i = 0; i < 3; i++) {
            mvc().perform(get("/api/courses").header(HEADER, client))
                    .andExpect(status().isOk());
        }

        for (String limit : new String[] {"1", "0", "-1"}) {
            mvc().perform(get("/api/clients/me/requests")
                            .param("limit", limit).header(HEADER, client))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1));
        }
    }

    @Test
    @DisplayName("L1 L5 L6: no limit returns 50 entries; limits 500 and "
            + "501 return 500")
    void limitDefaultsToFiftyAndStopsAtFiveHundred() throws Exception {
        String client = UUID.randomUUID().toString();
        for (int i = 0; i < 501; i++) {
            mvc().perform(get("/api/courses/" + UNKNOWN_ID)
                            .header(HEADER, client))
                    .andExpect(status().isNotFound());
        }

        mvc().perform(get("/api/clients/me/requests").header(HEADER, client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(50));
        int[][] limitAndSize = {{499, 499}, {500, 500}, {501, 500}};
        for (int[] expected : limitAndSize) {
            mvc().perform(get("/api/clients/me/requests")
                            .param("limit", String.valueOf(expected[0]))
                            .header(HEADER, client))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(expected[1]));
        }
    }

    @Test
    @DisplayName("L7: a limit that is not a number returns 400")
    void nonNumericLimitIsRejected() throws Exception {
        mvc().perform(get("/api/clients/me/requests").param("limit", "lots")
                        .header(HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid value for limit"));
    }
}
