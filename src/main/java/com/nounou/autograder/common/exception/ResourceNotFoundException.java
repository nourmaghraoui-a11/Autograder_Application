package com.nounou.autograder.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when a requested domain entity does not exist.
 */
public class ResourceNotFoundException extends AutograderException {

    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "Ressource introuvable", message);
    }
}
