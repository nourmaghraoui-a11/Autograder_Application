package com.nounou.autograder.grading.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Teacher request to manually adjust a submission's grade.
 */
public record OverrideGradeRequest(
        @NotNull(message = "La nouvelle note est obligatoire.")
        @DecimalMin(value = "0.0", message = "La note ne peut pas être négative.")
        Double newScore,

        @NotBlank(message = "La justification de l'ajustement manuel est obligatoire.")
        @Size(max = 1000, message = "La justification ne doit pas dépasser 1000 caractères.")
        String reason
) {
}
