/*
    AI usage: Client request tracking tests: Opus 5.5, ~180K tokens
    AI usage: Static analysis regression tests: Fable 5.2,
    token count unavailable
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

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.perihelionApi.ApiTestSupport;

class ClientApiTest extends ApiTestSupport {

    private static final String HEADER = "X-Client-Id";

    private static final String[] DISGUISED_PATHS =
            {"/api;x=1/courses", "/%61pi/courses"};

    @Test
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
    void unknownClientHasEmptySummary() throws Exception {
        String client = UUID.randomUUID().toString();

        mvc().perform(get("/api/clients/me/summary").header(HEADER, client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRequests").value(0))
                .andExpect(jsonPath("$.firstSeen").doesNotExist());
    }

    @Test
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
    void malformedHeaderIsRejectedOnDisguisedApiPaths() throws Exception {
        for (String uri : DISGUISED_PATHS) {
            mvc().perform(get(URI.create(uri)).header(HEADER, "nope"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Invalid X-Client-Id header"));
        }
    }

    @Test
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
    void missingHeaderIsStillAllowedOnCatalogEndpoints() throws Exception {
        mvc().perform(get("/api/courses")).andExpect(status().isOk());

        mvc().perform(get("/api/clients/me/summary"))
                .andExpect(status().isBadRequest());
    }
}
