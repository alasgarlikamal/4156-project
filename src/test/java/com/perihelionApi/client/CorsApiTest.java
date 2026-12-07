/*
    AI usage: Web client CORS tests: Opus 5.5, ~60K tokens
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.client;

import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.perihelionApi.ApiTestSupport;

/**
 * API tests for cross-origin access to the /api paths, as set up by
 * {@link CorsConfig}. The whole application runs with nothing mocked.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Kind of request: K1 a preflight; K2 any other request with an Origin
 *     header; K3 a request with no Origin header (all valid).</li>
 * <li>Origin: O1 allowed (valid).</li>
 * <li>Access-Control-Request-Method of a preflight: M1 GET, POST, PUT,
 *     DELETE or OPTIONS (valid); M2 any other method (invalid).</li>
 * <li>Access-Control-Request-Headers of a preflight: A1 Content-Type and
 *     X-Client-Id (valid); A2 any other header (invalid).</li>
 * <li>Response to a request with an Origin header: R1 written by a
 *     controller (valid); R2 the 400 for an X-Client-Id header that is not
 *     a UUID (invalid).</li>
 * </ul>
 */
@DisplayName("CORS on /api paths")
class CorsApiTest extends ApiTestSupport {

    private static final String ORIGIN = "http://localhost:5173";

    @Test
    @DisplayName("K1 O1 M1 A1: a preflight for POST allows the origin "
            + "and x-client-id")
    void preflightAllowsClientIdHeader() throws Exception {
        mvc().perform(options("/api/tasks")
                        .header("Origin", ORIGIN)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers",
                                "content-type, x-client-id"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin",
                        ORIGIN))
                .andExpect(header().string("Access-Control-Allow-Headers",
                        containsStringIgnoringCase("x-client-id")));
    }

    @Test
    @DisplayName("K2 O1 R1: a GET with an Origin header gets "
            + "Access-Control-Allow-Origin")
    void simpleRequestGetsAllowOriginHeader() throws Exception {
        mvc().perform(get("/api/courses").header("Origin", ORIGIN)
                        .header("X-Client-Id", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin",
                        ORIGIN));
    }

    @Test
    @DisplayName("K2 O1 R2: the 400 for a non-UUID X-Client-Id still "
            + "carries Access-Control-Allow-Origin")
    void malformedHeaderErrorStillCarriesCorsHeaders() throws Exception {
        mvc().perform(get("/api/courses").header("Origin", ORIGIN)
                        .header("X-Client-Id", "nope"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Access-Control-Allow-Origin",
                        ORIGIN));
    }

    @Test
    @DisplayName("K1 K2 O1 M1 A1 R1: a preflight is not logged; the "
            + "GET after it is")
    void preflightIsNotLogged() throws Exception {
        String client = UUID.randomUUID().toString();
        mvc().perform(options("/api/courses")
                        .header("Origin", ORIGIN)
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers",
                                "x-client-id"))
                .andExpect(status().isOk());
        mvc().perform(get("/api/courses").header("Origin", ORIGIN)
                        .header("X-Client-Id", client))
                .andExpect(status().isOk());

        mvc().perform(get("/api/clients/me/requests")
                        .header("X-Client-Id", client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].method").value("GET"));
    }

    @Test
    @DisplayName("K3: a request with no Origin header gets no "
            + "Access-Control-Allow-Origin header")
    void requestWithoutOriginGetsNoAllowOriginHeader() throws Exception {
        mvc().perform(get("/api/courses"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(
                        "Access-Control-Allow-Origin"));
    }

    @Test
    @DisplayName("K1 O1 M2: a preflight for PATCH returns 403 without "
            + "Access-Control-Allow-Origin")
    void preflightForMethodThatIsNotAllowedIsRefused() throws Exception {
        mvc().perform(options("/api/tasks")
                        .header("Origin", ORIGIN)
                        .header("Access-Control-Request-Method", "PATCH"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(
                        "Access-Control-Allow-Origin"));
    }

    @Test
    @DisplayName("K1 O1 M1 A2: a preflight that asks for Authorization "
            + "returns 403")
    void preflightForHeaderThatIsNotAllowedIsRefused() throws Exception {
        mvc().perform(options("/api/tasks")
                        .header("Origin", ORIGIN)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers",
                                "authorization"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(
                        "Access-Control-Allow-Origin"));
    }
}
