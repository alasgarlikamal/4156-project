/*
    AI usage: Client request tracking: Opus 5.5, ~180K tokens
    AI usage: Static analysis fixes: Fable 5.2, token count unavailable
 */
package com.perihelionApi.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.PathContainer;
import org.springframework.http.server.RequestPath;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Logs every API request against the client instance named in the
 * X-Client-Id header. The header is optional, but must be a UUID if sent.
 */
public final class ClientRequestFilter extends OncePerRequestFilter {

    /** Body returned when the header is not a UUID. */
    private static final String INVALID_HEADER_BODY =
            "{\"message\":\"Invalid " + ClientRequestService.CLIENT_ID_HEADER
                    + " header\",\"fieldErrors\":{}}";

    /** Records requests. */
    private final ClientRequestService requestService;

    /**
     * Creates the filter.
     *
     * @param requestService the service that records requests
     */
    public ClientRequestFilter(final ClientRequestService requestService) {
        this.requestService = requestService;
    }

    @Override
    protected boolean shouldNotFilter(final HttpServletRequest request) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        try {
            return !matchedPath(request).startsWith("/api/");
        } catch (IllegalArgumentException exception) {
            // A path that cannot be decoded, such as /api/courses;x=%zz,
            // cannot be shown to lie outside the API. It is checked and
            // logged like any other API request.
            return false;
        }
    }

    // The path as Spring MVC matches it: percent-decoded and without ";"
    // path parameters. The raw URI of /api;x=1/courses or /%61pi/courses
    // does not start with /api/, yet both reach the API.
    private static String matchedPath(final HttpServletRequest request) {
        StringBuilder path = new StringBuilder();
        for (PathContainer.Element element : RequestPath
                .parse(request.getRequestURI(), request.getContextPath())
                .pathWithinApplication().elements()) {
            if (element instanceof PathContainer.PathSegment segment) {
                path.append(segment.valueToMatch());
            } else {
                path.append(element.value());
            }
        }
        return path.toString();
    }

    @Override
    protected void doFilterInternal(final HttpServletRequest request,
            final HttpServletResponse response, final FilterChain chain)
            throws ServletException, IOException {
        String header =
                request.getHeader(ClientRequestService.CLIENT_ID_HEADER);
        String clientId = null;
        if (header != null) {
            if (!ClientRequestService.isValidClientId(header)) {
                response.setStatus(HttpStatus.BAD_REQUEST.value());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.getWriter().write(INVALID_HEADER_BODY);
                return;
            }
            clientId = UUID.fromString(header.trim()).toString();
        }
        // An exception that leaves the chain is turned into a 500 only
        // after this filter returns; until then the response still says 200.
        int status = HttpStatus.INTERNAL_SERVER_ERROR.value();
        try {
            chain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            record(clientId, request, status);
        }
    }

    // The log must not change the outcome of the request it describes, so a
    // failed write is reported and dropped.
    private void record(final String clientId,
            final HttpServletRequest request, final int status) {
        try {
            requestService.record(clientId, request.getMethod(),
                    request.getRequestURI(), status);
        } catch (RuntimeException exception) {
            logger.warn("Could not record the request in the client log",
                    exception);
        }
    }
}
