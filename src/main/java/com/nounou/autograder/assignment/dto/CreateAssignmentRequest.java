package com.nounou.autograder.assignment.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Metadata payload when publishing a new assignment.
 */
public record CreateAssignmentRequest(
        @NotBlank(message = "Le titre du devoir est obligatoire.")
        @Size(min = 2, max = 255, message = "Le titre doit contenir entre 2 et 255 caractères.")
        String title,

        @Size(max = 10000, message = "La description est trop longue.")
        String description,

        Instant deadline,

        @Min(value = 1, message = "Le nombre maximal de soumissions doit être d'au moins 1.")
        @Max(value = 100, message = "Le nombre maximal de soumissions ne peut pas dépasser 100.")
        Integer maxSubmissions,

        @DecimalMin(value = "0.0", message = "La pénalité de retard ne peut pas être négative.")
        @DecimalMax(value = "1.0", message = "La pénalité de retard par jour ne peut pas dépasser 1.0 (100%).")
        Double latePenaltyPerDay,

        String configYaml
) {
}
