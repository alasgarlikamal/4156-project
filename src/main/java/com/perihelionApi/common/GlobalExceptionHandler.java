/* copilot wrote this file, 81k tokens */
/* AI usage: Static analysis fixes: Fable 5.2, token count unavailable */
/* AI usage: SQLite constraint errors as 409: Fable 5.2, token count
   unavailable */
package com.perihelionApi.common;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Translates exceptions thrown by controllers into HTTP error responses.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** Message for a request that a database rule refused. */
    private static final String DATA_CONFLICT_MESSAGE =
            "Request conflicts with existing data";

    /** SQLite's result code for a broken unique, key or check rule. */
    private static final int SQLITE_CONSTRAINT = 19;

    /** Keeps the primary result code of an extended SQLite code. */
    private static final int PRIMARY_CODE_MASK = 0xFF;

    /**
     * Handles bean validation failures on request bodies.
     *
     * @param exception the validation failure
     * @return a 400 response listing the invalid fields
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            final MethodArgumentNotValidException exception) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors().forEach(fieldError ->
                fieldErrors.putIfAbsent(fieldError.getField(),
                        fieldError.getDefaultMessage()));
        exception.getBindingResult().getGlobalErrors().forEach(objectError ->
                fieldErrors.putIfAbsent(objectError.getObjectName(),
                        objectError.getDefaultMessage()));
        return json(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("Validation failed", fieldErrors));
    }

    /**
     * Handles invalid requests detected outside bean validation.
     *
     * @param exception the failure
     * @return a 400 response carrying the exception message
     */
    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(
            final BadRequestException exception) {
        return json(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(exception.getMessage(), Map.of()));
    }

    /**
     * Handles request bodies that cannot be parsed.
     *
     * @param exception the parsing failure
     * @return a 400 response
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(
            final HttpMessageNotReadableException exception) {
        return json(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("Malformed request body", Map.of()));
    }

    /**
     * Handles path or query parameters that cannot be converted.
     *
     * @param exception the conversion failure
     * @return a 400 response naming the offending parameter
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            final MethodArgumentTypeMismatchException exception) {
        return json(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(
                        "Invalid value for " + exception.getName(), Map.of()));
    }

    /**
     * Handles required query parameters that were not sent.
     *
     * @param exception the missing parameter
     * @return a 400 response naming the missing parameter
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(
            final MissingServletRequestParameterException exception) {
        return json(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("Missing required parameter "
                        + exception.getParameterName(), Map.of()));
    }

    /**
     * Handles lookups for resources that do not exist.
     *
     * @param exception the lookup failure
     * @return a 404 response carrying the exception message
     */
    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(
            final NotFoundException exception) {
        return json(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(exception.getMessage(), Map.of()));
    }

    /**
     * Handles requests that conflict with existing resources.
     *
     * @param exception the conflict
     * @return a 409 response carrying the exception message
     */
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(
            final ConflictException exception) {
        return json(HttpStatus.CONFLICT)
                .body(new ErrorResponse(exception.getMessage(), Map.of()));
    }

    /**
     * Handles database constraint violations.
     *
     * @param exception the constraint violation
     * @return a 409 response
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(
            final DataIntegrityViolationException exception) {
        return json(HttpStatus.CONFLICT)
                .body(new ErrorResponse(DATA_CONFLICT_MESSAGE, Map.of()));
    }

    /**
     * Handles database errors that Hibernate does not classify. Its SQLite
     * dialect reports a broken unique, foreign key or check rule this way,
     * so those are answered as conflicts. Any other error is thrown again.
     *
     * @param exception the database error
     * @return a 409 response for a broken database rule
     */
    @ExceptionHandler(JpaSystemException.class)
    public ResponseEntity<ErrorResponse> handleJpaSystem(
            final JpaSystemException exception) {
        if (exception.getMostSpecificCause() instanceof SQLException cause
                && (cause.getErrorCode() & PRIMARY_CODE_MASK)
                        == SQLITE_CONSTRAINT) {
            return json(HttpStatus.CONFLICT)
                    .body(new ErrorResponse(DATA_CONFLICT_MESSAGE, Map.of()));
        }
        throw exception;
    }

    // Errors are always written as JSON. Without a content type the body
    // is negotiated against the request's Accept header, and a client that
    // asked only for text/calendar got a 500 in place of the error.
    private static ResponseEntity.BodyBuilder json(final HttpStatus status) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON);
    }
}
