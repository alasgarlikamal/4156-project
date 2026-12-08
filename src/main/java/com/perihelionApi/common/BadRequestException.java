/* copilot wrote this file, 81k tokens */
/* AI usage: Static analysis fixes: Fable 5.2, token count unavailable */
package com.perihelionApi.common;

/**
 * Indicates that a request parameter combination is invalid.
 */
public class BadRequestException extends RuntimeException {

    /** Serialization version. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message the validation message
     */
    public BadRequestException(final String message) {
        super(message);
    }
}
