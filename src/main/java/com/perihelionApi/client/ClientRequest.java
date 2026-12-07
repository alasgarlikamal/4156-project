/*
    AI usage: Client request tracking: Opus 5.5, ~180K tokens
 */
package com.perihelionApi.client;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * One API request, recorded with the client instance that sent it.
 */
@Entity
@Table(name = "client_request", indexes = @Index(
        name = "client_request_client_time_idx",
        columnList = "client_id, occurred_at"))
public class ClientRequest {

    /** Surrogate primary key. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The X-Client-Id of the sender, or null when none was sent. */
    @Column(name = "client_id", length = 36)
    private String clientId;

    /** HTTP method, such as GET or POST. */
    @Column(name = "method", nullable = false, length = 10)
    private String method;

    /** Request path without the query string. */
    @Column(name = "path", nullable = false, length = 255)
    private String path;

    /** HTTP status code returned to the client. */
    @Column(name = "status", nullable = false)
    private Integer status;

    /** When the request finished. */
    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    /**
     * Returns the primary key.
     *
     * @return the id, or null if not yet persisted
     */
    public Long getId() {
        return id;
    }

    /**
     * Sets the primary key.
     *
     * @param id the id
     */
    public void setId(final Long id) {
        this.id = id;
    }

    /**
     * Returns the sender's client id.
     *
     * @return the client id, or null
     */
    public String getClientId() {
        return clientId;
    }

    /**
     * Sets the sender's client id.
     *
     * @param clientId the client id, or null
     */
    public void setClientId(final String clientId) {
        this.clientId = clientId;
    }

    /**
     * Returns the HTTP method.
     *
     * @return the method
     */
    public String getMethod() {
        return method;
    }

    /**
     * Sets the HTTP method.
     *
     * @param method the method
     */
    public void setMethod(final String method) {
        this.method = method;
    }

    /**
     * Returns the request path.
     *
     * @return the path
     */
    public String getPath() {
        return path;
    }

    /**
     * Sets the request path.
     *
     * @param path the path
     */
    public void setPath(final String path) {
        this.path = path;
    }

    /**
     * Returns the response status code.
     *
     * @return the status
     */
    public Integer getStatus() {
        return status;
    }

    /**
     * Sets the response status code.
     *
     * @param status the status
     */
    public void setStatus(final Integer status) {
        this.status = status;
    }

    /**
     * Returns when the request finished.
     *
     * @return the timestamp
     */
    public Instant getOccurredAt() {
        return occurredAt;
    }

    /**
     * Sets when the request finished.
     *
     * @param occurredAt the timestamp
     */
    public void setOccurredAt(final Instant occurredAt) {
        this.occurredAt = occurredAt;
    }
}
