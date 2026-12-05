package com.nounou.autograder.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an operation conflicts with existing state (duplicate email, concurrent submission, etc.).
 */
public class ConflictException extends AutograderException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, "Conflit de ressource", message);
    }
}
