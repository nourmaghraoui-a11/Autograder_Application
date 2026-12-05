package com.nounou.autograder.course.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload to create a new course.
 */
public record CreateCourseRequest(
        @NotBlank(message = "Le nom du cours est obligatoire.")
        @Size(min = 2, max = 255, message = "Le nom du cours doit contenir entre 2 et 255 caractères.")
        String name
) {
}
