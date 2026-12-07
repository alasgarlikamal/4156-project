/*
    AI usage: Client request tracking: Opus 5.5, ~180K tokens
 */
package com.perihelionApi.client;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lets a client instance read back its own request activity.
 */
@RestController
@RequestMapping("/api/clients/me")
public class ClientController {

    /** Request log queries. */
    private final ClientRequestService requestService;

    /**
     * Creates the controller.
     *
     * @param requestService the request log service
     */
    public ClientController(final ClientRequestService requestService) {
        this.requestService = requestService;
    }

    /**
     * Lists the caller's most recent requests.
     *
     * @param clientId the X-Client-Id header
     * @param limit    how many entries to return, at most 500
     * @return the requests, newest first
     */
    @GetMapping("/requests")
    public List<ClientRequestResponse> requests(
            @RequestHeader(name = ClientRequestService.CLIENT_ID_HEADER,
                    required = false) final String clientId,
            @RequestParam(defaultValue = "50") final int limit) {
        return requestService.recent(
                ClientRequestService.requireClientId(clientId), limit);
    }

    /**
     * Returns the caller's activity totals.
     *
     * @param clientId the X-Client-Id header
     * @return the summary
     */
    @GetMapping("/summary")
    public ClientSummaryResponse summary(
            @RequestHeader(name = ClientRequestService.CLIENT_ID_HEADER,
                    required = false) final String clientId) {
        return requestService.summary(
                ClientRequestService.requireClientId(clientId));
    }
}
