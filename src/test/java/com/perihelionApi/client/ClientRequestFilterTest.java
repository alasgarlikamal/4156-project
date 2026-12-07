/*
    AI usage: Client request tracking tests: Opus 5.5, ~180K tokens
    AI usage: Static analysis regression tests: Fable 5.2, token count
    unavailable
 */
package com.perihelionApi.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.ServletException;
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

    // Static analysis finding AI-4: a request that ended in an unhandled
    // exception was logged with the response's default status, 200.
    @Test
    void recordsServerErrorWhenTheChainThrows() {
        UUID clientId = UUID.randomUUID();
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/api/courses");
        request.addHeader("X-Client-Id", clientId.toString());
        MockFilterChain chain = new MockFilterChain(new HttpServlet() {
            @Override
            protected void service(final HttpServletRequest req,
                    final HttpServletResponse res) throws ServletException {
                throw new ServletException("handler failed");
            }
        });

        assertThatThrownBy(() -> filter.doFilter(request,
                new MockHttpServletResponse(), chain))
                .isInstanceOf(ServletException.class);

        verify(service).record(clientId.toString(), "GET", "/api/courses",
                500);
    }

    // Found while checking AI-4: a failed log write used to replace the
    // response of a request that had already succeeded.
    @Test
    void keepsTheResponseWhenTheLogWriteFails() throws Exception {
        doThrow(new IllegalStateException("database is locked"))
                .when(service).record(any(), any(), any(), anyInt());
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/api/courses");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain(new HttpServlet() {
            @Override
            protected void service(final HttpServletRequest req,
                    final HttpServletResponse res) {
                res.setStatus(201);
            }
        });

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(201);
    }

    // Found while checking the client id handling: UUID.fromString accepts
    // short groups, so 1-1-1-1-1 passed as a client id.
    @Test
    void rejectsClientIdThatIsNotInThe36CharacterForm() throws Exception {
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/api/courses");
        request.addHeader("X-Client-Id", "1-1-1-1-1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(chain.getRequest()).isNull();
        verifyNoInteractions(service);
    }

    // Finding AI-3 of the static analysis after run: the raw URI of these
    // paths does not start with /api/, so the filter let them through.
    @Test
    void checksTheHeaderOnApiPathsWithParametersOrEncoding()
            throws Exception {
        for (String uri : new String[] {"/api;x=1/courses",
                "/%61pi/courses"}) {
            MockHttpServletRequest request =
                    new MockHttpServletRequest("GET", uri);
            request.addHeader("X-Client-Id", "not-a-uuid");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(chain.getRequest()).isNull();
        }
        verifyNoInteractions(service);
    }

    // Found by the re-check of finding AI-3: decoding the path to decide
    // whether it is an API path threw on a malformed escape in a path
    // parameter, before the header check and outside the request log.
    @Test
    void checksTheHeaderWhenThePathCannotBeDecoded() throws Exception {
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/api/courses;x=%zz");
        request.addHeader("X-Client-Id", "not-a-uuid");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(chain.getRequest()).isNull();
        verifyNoInteractions(service);
    }

    @Test
    void logsARequestWhosePathCannotBeDecoded() throws Exception {
        UUID clientId = UUID.randomUUID();
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/api/courses;x=%zz");
        request.addHeader("X-Client-Id", clientId.toString());
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        verify(service).record(clientId.toString(), "GET",
                "/api/courses;x=%zz", 200);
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
