package com.nounou.autograder.assignment.dto;

import com.nounou.autograder.assignment.Assignment;

import java.time.Instant;

/**
 * Assignment DTO. Hidden test archive paths are never exposed, and {@code configYaml}
 * is only populated for the owning teacher or an administrator.
 */
public record AssignmentResponse(
        Long id,
        Long courseId,
        String title,
        String description,
        String configYaml,
        Instant deadline,
        int maxSubmissions,
        double latePenaltyPerDay,
        double maxScore,
        Instant createdAt
) {
    public static AssignmentResponse from(Assignment assignment, double maxScore, boolean includeConfig) {
        return new AssignmentResponse(
                assignment.getId(),
                assignment.getCourse().getId(),
                assignment.getTitle(),
                assignment.getDescription(),
                includeConfig ? assignment.getConfigYaml() : null,
                assignment.getDeadline(),
                assignment.getMaxSubmissions(),
                assignment.getLatePenaltyPerDay(),
                maxScore,
                assignment.getCreatedAt()
        );
    }
}
