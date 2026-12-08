/*
    AI usage: Client request tracking tests: Opus 5.5, ~180K tokens
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.client;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.perihelionApi.common.GlobalExceptionHandler;

/**
 * Unit tests for the two handlers of {@link ClientController},
 * {@code requests} and {@code summary}, and their request validation. The
 * {@link ClientRequestService} is a Mockito mock.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>X-Client-Id header: H1 a UUID in lower case; H2 a UUID in upper case
 *     (both valid); H3 absent; H4 blank; H5 not a UUID (all invalid).</li>
 * <li>limit, of {@code requests}: L1 absent; L2 a whole number (both
 *     valid); L3 not a number (invalid).</li>
 * </ul>
 */
@WebMvcTest(ClientController.class)
@Import(GlobalExceptionHandler.class)
@DisplayName("ClientController")
class ClientControllerTest {

    private static final String CLIENT_ID =
            "6f1c2a8e-3b4d-4e5f-9a0b-1c2d3e4f5a6b";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ClientRequestService requestService;

    @Test
    @DisplayName("H1 L1: requests without a limit asks the service for "
            + "50 entries")
    void requestsReturnsCallerLog() throws Exception {
        when(requestService.recent(CLIENT_ID, 50)).thenReturn(List.of(
                new ClientRequestResponse(7L, "GET", "/api/courses", 200,
                        NOW)));

        mockMvc.perform(get("/api/clients/me/requests")
                        .header("X-Client-Id", CLIENT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].method").value("GET"))
                .andExpect(jsonPath("$[0].path").value("/api/courses"))
                .andExpect(jsonPath("$[0].status").value(200));
    }

    @Test
    @DisplayName("H2 L2: requests passes on limit 5 and the id in lower case")
    void requestsPassesLimitAndNormalizesHeader() throws Exception {
        when(requestService.recent(CLIENT_ID, 5)).thenReturn(List.of());

        mockMvc.perform(get("/api/clients/me/requests")
                        .param("limit", "5")
                        .header("X-Client-Id", CLIENT_ID.toUpperCase()))
                .andExpect(status().isOk());

        verify(requestService).recent(CLIENT_ID, 5);
    }

    @Test
    @DisplayName("H1: summary returns the caller's totals from the service")
    void summaryReturnsTotals() throws Exception {
        when(requestService.summary(CLIENT_ID)).thenReturn(
                new ClientSummaryResponse(CLIENT_ID, 4, 3, NOW, NOW));

        mockMvc.perform(get("/api/clients/me/summary")
                        .header("X-Client-Id", CLIENT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientId").value(CLIENT_ID))
                .andExpect(jsonPath("$.totalRequests").value(4))
                .andExpect(jsonPath("$.successfulRequests").value(3));
    }

    @Test
    @DisplayName("H3: summary without the header returns 400")
    void missingHeaderReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/clients/me/summary"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("X-Client-Id header is required"));

        verifyNoInteractions(requestService);
    }

    @Test
    @DisplayName("H5: requests with a header that is not a UUID returns 400")
    void malformedHeaderReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/clients/me/requests")
                        .header("X-Client-Id", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid X-Client-Id header"));

        verifyNoInteractions(requestService);
    }

    @Test
    @DisplayName("H1 L3: requests with a limit that is not a number "
            + "returns 400")
    void nonNumericLimitReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/clients/me/requests")
                        .param("limit", "lots")
                        .header("X-Client-Id", UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid value for limit"));
    }

    @Test
    @DisplayName("H4: requests with a blank header returns 400")
    void blankHeaderReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/clients/me/requests")
                        .header("X-Client-Id", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("X-Client-Id header is required"));

        verifyNoInteractions(requestService);
    }
}
