package com.nounou.autograder.submission.dto;

import com.nounou.autograder.submission.Submission;

import java.time.Instant;

/**
 * Immediate response returned with HTTP 202 Accepted when a submission is queued.
 */
public record SubmissionAcceptedResponse(
        Long submissionId,
        Long assignmentId,
        int attemptNumber,
        String status,
        Instant submittedAt
) {
    public static SubmissionAcceptedResponse from(Submission submission) {
        return new SubmissionAcceptedResponse(
                submission.getId(),
                submission.getAssignment().getId(),
                submission.getAttemptNumber(),
                submission.getStatus().name(),
                submission.getSubmittedAt()
        );
    }
}
