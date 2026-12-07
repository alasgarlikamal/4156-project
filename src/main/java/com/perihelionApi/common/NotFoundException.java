/* AI usage: Static analysis fixes: Fable 5.2, token count unavailable */
package com.perihelionApi.common;

/**
 * Thrown when a requested resource does not exist.
 */
public class NotFoundException extends RuntimeException {

    /** Serialization version. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates a new not-found exception.
     *
     * @param message a description of what was not found
     */
    public NotFoundException(final String message) {
        super(message);
    }

}
