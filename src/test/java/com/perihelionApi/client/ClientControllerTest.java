/*
    AI usage: Client request tracking tests: Opus 5.5, ~180K tokens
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

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.perihelionApi.common.GlobalExceptionHandler;

@WebMvcTest(ClientController.class)
@Import(GlobalExceptionHandler.class)
class ClientControllerTest {

    private static final String CLIENT_ID =
            "6f1c2a8e-3b4d-4e5f-9a0b-1c2d3e4f5a6b";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ClientRequestService requestService;

    @Test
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
    void requestsPassesLimitAndNormalizesHeader() throws Exception {
        when(requestService.recent(CLIENT_ID, 5)).thenReturn(List.of());

        mockMvc.perform(get("/api/clients/me/requests")
                        .param("limit", "5")
                        .header("X-Client-Id", CLIENT_ID.toUpperCase()))
                .andExpect(status().isOk());

        verify(requestService).recent(CLIENT_ID, 5);
    }

    @Test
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
    void missingHeaderReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/clients/me/summary"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("X-Client-Id header is required"));

        verifyNoInteractions(requestService);
    }

    @Test
    void malformedHeaderReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/clients/me/requests")
                        .header("X-Client-Id", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid X-Client-Id header"));

        verifyNoInteractions(requestService);
    }

    @Test
    void nonNumericLimitReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/clients/me/requests")
                        .param("limit", "lots")
                        .header("X-Client-Id", UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid value for limit"));
    }
}
