package com.nounou.autograder.plagiarism.dto;

import java.time.Instant;

/**
 * Pairwise plagiarism report entry returned to the course owner.
 */
public record PlagiarismMatchResponse(
        Long submissionAId,
        Long studentAId,
        String studentAEmail,
        String studentAName,
        Long submissionBId,
        Long studentBId,
        String studentBEmail,
        String studentBName,
        double similarityScore,
        Instant computedAt
) {
}
