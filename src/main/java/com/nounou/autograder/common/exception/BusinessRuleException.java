package com.nounou.autograder.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an operation violates a business rule (deadlines, submission limits, invalid state).
 */
public class BusinessRuleException extends AutograderException {

    public BusinessRuleException(String message) {
        super(HttpStatus.BAD_REQUEST, "Règle métier non respectée", message);
    }

    public BusinessRuleException(HttpStatus status, String message) {
        super(status, "Règle métier non respectée", message);
    }
}
