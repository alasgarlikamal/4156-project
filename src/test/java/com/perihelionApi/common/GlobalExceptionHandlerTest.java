/*
    AI usage: Exception handler unit tests: Fable 5.2, token count
    unavailable
 */
package com.perihelionApi.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.SQLException;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.jpa.JpaSystemException;

/**
 * Unit tests for the database error handlers of
 * {@link GlobalExceptionHandler}. No test doubles are needed.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Root cause of a {@code JpaSystemException}: J1 an SQL error with
 *     SQLite's constraint code 19, plain or extended (conflict); J2 an SQL
 *     error with another code; J3 not an SQL error (neither handled).</li>
 * <li>{@code DataIntegrityViolationException}: D1 any (conflict).</li>
 * </ul>
 */
@DisplayName("GlobalExceptionHandler database errors")
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler =
            new GlobalExceptionHandler();

    @ParameterizedTest(name = "SQLite result code {0}")
    @DisplayName("J1: a broken database rule is answered with 409")
    @ValueSource(ints = {19, 275, 787, 1555, 2067})
    void constraintErrorsAreConflicts(final int code) {
        assertConflict(handler.handleJpaSystem(jpaError(
                new SQLException("constraint failed", null, code))));
    }

    @ParameterizedTest(name = "SQLite result code {0}")
    @DisplayName("J2: any other database error is thrown again")
    @ValueSource(ints = {0, 1, 5, 18, 20, 4864})
    void otherSqlErrorsAreNotHandled(final int code) {
        JpaSystemException error = jpaError(
                new SQLException("database error", null, code));

        assertSame(error, assertThrows(JpaSystemException.class,
                () -> handler.handleJpaSystem(error)));
    }

    @Test
    @DisplayName("J3: an error without an SQL cause is thrown again")
    void errorsWithoutAnSqlCauseAreNotHandled() {
        JpaSystemException error = new JpaSystemException(
                new IllegalStateException("no database involved"));

        assertSame(error, assertThrows(JpaSystemException.class,
                () -> handler.handleJpaSystem(error)));
    }

    @Test
    @DisplayName("D1: a data integrity violation is answered with 409")
    void dataIntegrityViolationsAreConflicts() {
        assertConflict(handler.handleDataIntegrity(
                new DataIntegrityViolationException("duplicate")));
    }

    // Wraps the SQL error as Hibernate and Spring do.
    private static JpaSystemException jpaError(final SQLException cause) {
        return new JpaSystemException(
                new IllegalStateException("could not execute", cause));
    }

    private static void assertConflict(
            final ResponseEntity<ErrorResponse> response) {
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(MediaType.APPLICATION_JSON,
                response.getHeaders().getContentType());
        assertEquals(new ErrorResponse("Request conflicts with existing data",
                Map.of()), response.getBody());
    }
}
