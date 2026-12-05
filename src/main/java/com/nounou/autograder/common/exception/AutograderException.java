package com.nounou.autograder.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Base runtime exception for domain and application errors exposed through ProblemDetail responses.
 */
@Getter
public class AutograderException extends RuntimeException {

    private final HttpStatus status;
    private final String title;

    public AutograderException(HttpStatus status, String title, String message) {
        super(message);
        this.status = status;
        this.title = title;
    }

    public AutograderException(HttpStatus status, String title, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.title = title;
    }
}
