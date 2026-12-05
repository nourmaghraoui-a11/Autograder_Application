package com.nounou.autograder.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when a client or user exceeds the allowed rate limit for a sensitive operation.
 */
public class TooManyRequestsException extends AutograderException {

    public TooManyRequestsException(String message) {
        super(HttpStatus.TOO_MANY_REQUESTS, "Trop de tentatives", message);
    }
}
