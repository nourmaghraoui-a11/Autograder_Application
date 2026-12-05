package com.nounou.autograder.course.dto;

import com.nounou.autograder.course.Enrollment;

import java.time.Instant;

/**
 * Enrollment confirmation returned when a student joins a course.
 */
public record EnrollmentResponse(
        Long id,
        Long courseId,
        String courseName,
        Long studentId,
        Instant enrolledAt
) {
    public static EnrollmentResponse from(Enrollment enrollment) {
        return new EnrollmentResponse(
                enrollment.getId(),
                enrollment.getCourse().getId(),
                enrollment.getCourse().getName(),
                enrollment.getStudent().getId(),
                enrollment.getEnrolledAt()
        );
    }
}
