package com.nounou.autograder.submission.dto;

import com.nounou.autograder.grading.TestResult;
import com.nounou.autograder.grading.dto.TestResultResponse;
import com.nounou.autograder.submission.Submission;

import java.time.Instant;
import java.util.List;

/**
 * Detailed submission view including status, score, and per-test grading details.
 */
public record SubmissionResponse(
        Long id,
        Long assignmentId,
        Long studentId,
        String studentEmail,
        String studentName,
        int attemptNumber,
        String status,
        Double score,
        Double maxScore,
        Instant submittedAt,
        Instant finishedAt,
        String overrideReason,
        List<TestResultResponse> testResults
) {
    public static SubmissionResponse from(Submission submission, List<TestResult> results) {
        List<TestResultResponse> testDtos = results.stream()
                .map(r -> new TestResultResponse(
                        r.getTestName(),
                        r.isPassed(),
                        r.getPointsEarned(),
                        r.getMessage()))
                .toList();

        return new SubmissionResponse(
                submission.getId(),
                submission.getAssignment().getId(),
                submission.getStudent().getId(),
                submission.getStudent().getEmail(),
                submission.getStudent().getFullName(),
                submission.getAttemptNumber(),
                submission.getStatus().name(),
                submission.getScore(),
                submission.getMaxScore(),
                submission.getSubmittedAt(),
                submission.getFinishedAt(),
                submission.getOverrideReason(),
                testDtos
        );
    }
}
