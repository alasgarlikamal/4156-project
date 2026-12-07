/*
    AI usage: Client request tracking tests: Opus 5.5, ~180K tokens
 */
package com.perihelionApi.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

class ClientRequestFilterTest {

    private ClientRequestService service;
    private ClientRequestFilter filter;

    @BeforeEach
    void setUp() {
        service = mock(ClientRequestService.class);
        filter = new ClientRequestFilter(service);
    }

    @Test
    void recordsRequestWithValidClientId() throws Exception {
        UUID clientId = UUID.randomUUID();
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/api/courses");
        request.addHeader("X-Client-Id", clientId.toString().toUpperCase());
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest()).isSameAs(request);
        verify(service).record(clientId.toString(), "GET", "/api/courses",
                200);
    }

    @Test
    void recordsRequestWithoutClientIdAsAnonymous() throws Exception {
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/api/courses");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        verify(service).record(isNull(), any(), any(), anyInt());
    }

    @Test
    void recordsStatusSetByDownstreamHandler() throws Exception {
        UUID clientId = UUID.randomUUID();
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/api/courses/99");
        request.addHeader("X-Client-Id", clientId.toString());
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain(new HttpServlet() {
            @Override
            protected void service(final HttpServletRequest req,
                    final HttpServletResponse res) {
                res.setStatus(404);
            }
        });

        filter.doFilter(request, response, chain);

        verify(service).record(clientId.toString(), "GET", "/api/courses/99",
                404);
    }

    @Test
    void rejectsMalformedClientIdWithoutCallingChain() throws Exception {
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/api/courses");
        request.addHeader("X-Client-Id", "not-a-uuid");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString())
                .contains("Invalid X-Client-Id header");
        assertThat(chain.getRequest()).isNull();
        verifyNoInteractions(service);
    }

    @Test
    void ignoresPreflightRequests() throws Exception {
        MockHttpServletRequest request =
                new MockHttpServletRequest("OPTIONS", "/api/courses");
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isSameAs(request);
        verifyNoInteractions(service);
    }

    @Test
    void ignoresNonApiPaths() throws Exception {
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/actuator/health");
        request.addHeader("X-Client-Id", "not-a-uuid");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isSameAs(request);
        verifyNoInteractions(service);
    }
}
