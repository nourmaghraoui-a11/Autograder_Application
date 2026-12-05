package com.nounou.autograder.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when authentication fails due to missing, invalid, or expired credentials/tokens.
 */
public class UnauthorizedException extends AutograderException {

    public UnauthorizedException(String message) {
        super(HttpStatus.UNAUTHORIZED, "Authentification requise", message);
    }
}
