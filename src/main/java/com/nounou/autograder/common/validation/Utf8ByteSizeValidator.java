package com.nounou.autograder.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.nio.charset.StandardCharsets;

/**
 * Constraint validator checking UTF-8 byte length for {@link Utf8ByteSize}.
 */
public class Utf8ByteSizeValidator implements ConstraintValidator<Utf8ByteSize, String> {

    private int maxBytes;

    @Override
    public void initialize(Utf8ByteSize constraintAnnotation) {
        this.maxBytes = constraintAnnotation.max();
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        return value.getBytes(StandardCharsets.UTF_8).length <= maxBytes;
    }
}
