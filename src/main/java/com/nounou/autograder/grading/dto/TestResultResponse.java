package com.nounou.autograder.grading.dto;

/**
 * Per-test grading outcome DTO.
 */
public record TestResultResponse(
        String testName,
        boolean passed,
        double pointsEarned,
        String message
) {
}
