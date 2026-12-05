package com.nounou.autograder.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an uploaded ZIP archive fails security or structural validation.
 */
public class InvalidArchiveException extends AutograderException {

    public InvalidArchiveException(String message) {
        super(HttpStatus.BAD_REQUEST, "Archive ZIP invalide", message);
    }

    public InvalidArchiveException(String message, Throwable cause) {
        super(HttpStatus.BAD_REQUEST, "Archive ZIP invalide", message, cause);
    }
}
