package com.nounou.autograder.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an authenticated user attempts an action on a resource they do not own or cannot access.
 */
public class ForbiddenOperationException extends AutograderException {

    public ForbiddenOperationException(String message) {
        super(HttpStatus.FORBIDDEN, "Accès refusé", message);
    }
}
