package com.nounou.autograder.grading.dto;

import java.time.Instant;

/**
 * Summary row of a submission for an assignment results table.
 */
public record AssignmentResultResponse(
        Long submissionId,
        Long studentId,
        String studentEmail,
        String studentName,
        int attemptNumber,
        String status,
        Double score,
        Double maxScore,
        Instant submittedAt,
        Instant finishedAt,
        String overrideReason
) {
}
