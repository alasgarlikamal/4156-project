/* copilot wrote this file, 81k tokens */
package com.perihelionApi.common;

/**
 * Indicates that a request parameter combination is invalid.
 */
public class BadRequestException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message the validation message
     */
    public BadRequestException(final String message) {
        super(message);
    }
}
