/*
    AI usage: Client request tracking tests: Opus 5.5, ~180K tokens
    AI usage: Static analysis regression tests: Fable 5.2, token count
    unavailable
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Unit tests for {@link ClientRequestFilter}. The
 * {@link ClientRequestService} is a Mockito mock; the request, response and
 * filter chain are Spring's mock servlet objects.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Request method: M1 OPTIONS; M2 any other (both valid).</li>
 * <li>Request path: P1 a plain /api/ path; P2 an API path with a ";"
 *     parameter or a percent-encoded letter; P3 an API path with an escape
 *     that cannot be decoded; P4 outside /api/ (all valid).</li>
 * <li>X-Client-Id header: H1 absent; H2 a UUID in lower case; H3 a UUID in
 *     upper case; H4 a UUID with spaces around it (all valid); H5 not a
 *     UUID; H6 five short groups; H7 35 characters, just below the 36 of a
 *     UUID; H8 37, just above (all invalid).</li>
 * <li>Rest of the chain: C1 returns with the default status, 200; C2 sets
 *     another status (both valid); C3 throws (invalid).</li>
 * <li>Log write: L1 succeeds (valid); L2 throws (invalid).</li>
 * </ul>
 */
@DisplayName("ClientRequestFilter")
class ClientRequestFilterTest {

    private ClientRequestService service;
    private ClientRequestFilter filter;

    @BeforeEach
    void setUp() {
        service = mock(ClientRequestService.class);
        filter = new ClientRequestFilter(service);
    }

    @Test
    @DisplayName("M2 P1 H3 C1 L1: an upper-case UUID is logged in "
            + "lower case")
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
    @DisplayName("M2 P1 H1: no header is logged as a null client id")
    void recordsRequestWithoutClientIdAsAnonymous() throws Exception {
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/api/courses");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        verify(service).record(isNull(), any(), any(), anyInt());
    }

    @Test
    @DisplayName("H2 C2: a 404 set down the chain is the status logged")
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
    @DisplayName("H2 C3: a chain that throws is logged as 500")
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
    @DisplayName("H1 C2 L2: a failed log write leaves the 201 response "
            + "as it was")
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
    @DisplayName("H6: 1-1-1-1-1 returns 400, stops the chain and is not "
            + "logged")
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
    @DisplayName("P2 H5: /api;x=1/courses and /%61pi/courses with a "
            + "non-UUID header return 400")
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
    @DisplayName("P3 H5: the header is checked when the path cannot be "
            + "decoded")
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
    @DisplayName("P3 H2: a path that cannot be decoded is logged as it "
            + "was sent")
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
    @DisplayName("P1 H5: not-a-uuid returns 400, stops the chain and is "
            + "not logged")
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
    @DisplayName("M1: an OPTIONS request goes down the chain and is not "
            + "logged")
    void ignoresPreflightRequests() throws Exception {
        MockHttpServletRequest request =
                new MockHttpServletRequest("OPTIONS", "/api/courses");
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isSameAs(request);
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("P4: a path outside /api/ is neither checked nor logged")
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

    @Test
    @DisplayName("H4: spaces around a UUID are dropped before it is logged")
    void recordsRequestWithSpacesAroundTheClientId() throws Exception {
        UUID clientId = UUID.randomUUID();
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/api/courses");
        request.addHeader("X-Client-Id", " " + clientId + " ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        verify(service).record(clientId.toString(), "GET", "/api/courses",
                200);
    }

    @Test
    @DisplayName("H7 H8: a client id one digit short or long returns 400")
    void rejectsClientIdOneDigitShortOrLong() throws Exception {
        String clientId = UUID.randomUUID().toString();
        for (String header : new String[] {clientId.substring(0, 35),
                clientId + "0"}) {
            MockHttpServletRequest request =
                    new MockHttpServletRequest("GET", "/api/courses");
            request.addHeader("X-Client-Id", header);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(chain.getRequest()).isNull();
        }
        verifyNoInteractions(service);
    }
}
