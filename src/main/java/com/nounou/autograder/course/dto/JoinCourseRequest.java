package com.nounou.autograder.course.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for a student to join a course using a join code.
 */
public record JoinCourseRequest(
        @NotBlank(message = "Le code d'inscription est obligatoire.")
        @Size(min = 6, max = 32, message = "Le code d'inscription a une longueur invalide.")
        String joinCode
) {
}
