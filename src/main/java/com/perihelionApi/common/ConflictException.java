/* AI usage: Static analysis fixes: Fable 5.2, token count unavailable */
package com.perihelionApi.common;

/**
 * Thrown when a request conflicts with the current state of a resource.
 */
public class ConflictException extends RuntimeException {

    /** Serialization version. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates a new conflict exception.
     *
     * @param message a description of the conflict
     */
    public ConflictException(final String message) {
        super(message);
    }

}
