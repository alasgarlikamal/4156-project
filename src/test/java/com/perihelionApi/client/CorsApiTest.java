/*
    AI usage: Web client CORS tests: Opus 5.5, ~60K tokens
 */
package com.perihelionApi.client;

import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.perihelionApi.ApiTestSupport;

class CorsApiTest extends ApiTestSupport {

    private static final String ORIGIN = "http://localhost:5173";

    @Test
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
    void simpleRequestGetsAllowOriginHeader() throws Exception {
        mvc().perform(get("/api/courses").header("Origin", ORIGIN)
                        .header("X-Client-Id", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin",
                        ORIGIN));
    }

    @Test
    void malformedHeaderErrorStillCarriesCorsHeaders() throws Exception {
        mvc().perform(get("/api/courses").header("Origin", ORIGIN)
                        .header("X-Client-Id", "nope"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Access-Control-Allow-Origin",
                        ORIGIN));
    }

    @Test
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
}
