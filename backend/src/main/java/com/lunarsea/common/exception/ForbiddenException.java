package com.lunarsea.common.exception;

/**
 * Raised when an authenticated account lacks the permission required for an
 * operation (for example a non-admin trying to manage the gallery).
 */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
