package com.nounou.autograder.course.dto;

import com.nounou.autograder.course.Course;

import java.time.Instant;

/**
 * Course representation. {@code joinCode} is populated only for the owning teacher or an administrator.
 */
public record CourseResponse(
        Long id,
        String name,
        String joinCode,
        Long teacherId,
        String teacherEmail,
        String teacherName,
        Instant createdAt
) {
    public static CourseResponse from(Course course, boolean includeJoinCode) {
        return new CourseResponse(
                course.getId(),
                course.getName(),
                includeJoinCode ? course.getJoinCode() : null,
                course.getTeacher().getId(),
                course.getTeacher().getEmail(),
                course.getTeacher().getFullName(),
                course.getCreatedAt()
        );
    }
}
