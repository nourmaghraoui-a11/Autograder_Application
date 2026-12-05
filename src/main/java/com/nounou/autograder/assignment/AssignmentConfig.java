package com.nounou.autograder.assignment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Strongly typed and validated representation of an assignment YAML configuration.
 */
public record AssignmentConfig(
        @NotBlank(message = "Le champ 'language' du YAML est obligatoire.")
        @Pattern(regexp = "(?i)java", message = "Seul le langage 'java' est supporté.")
        String language,

        @NotBlank(message = "Le champ 'image' du YAML est obligatoire.")
        @Pattern(
                regexp = "^[a-zA-Z0-9][a-zA-Z0-9._:/-]{1,127}$",
                message = "Le nom de l'image Docker est invalide.")
        String image,

        @NotNull(message = "La section 'tests' du YAML est obligatoire.")
        @Valid
        TestsConfig tests,

        @NotEmpty(message = "La liste 'grading' du YAML doit contenir au moins un test.")
        @Size(max = 200, message = "La liste 'grading' ne peut pas dépasser 200 tests.")
        @Valid
        List<GradingRule> grading,

        @NotNull(message = "La section 'limits' du YAML est obligatoire.")
        @Valid
        LimitsConfig limits
) {
    public double totalMaxScore() {
        return grading.stream().mapToDouble(GradingRule::points).sum();
    }

    public record TestsConfig(
            @NotBlank(message = "La commande d'exécution des tests ('tests.command') est obligatoire.")
            @Size(max = 255, message = "La commande d'exécution des tests est trop longue.")
            String command,

            @NotBlank(message = "Le répertoire des rapports ('tests.reportsDir') est obligatoire.")
            @Size(max = 255, message = "Le chemin 'tests.reportsDir' est trop long.")
            String reportsDir
    ) {
    }

    public record GradingRule(
            @NotBlank(message = "Chaque règle de notation doit spécifier un nom de test.")
            @Size(max = 255, message = "Le nom du test est trop long.")
            String test,

            @Positive(message = "Les points attribués à chaque test doivent être strictement positifs (> 0).")
            @Max(value = 1000, message = "Les points par test ne peuvent pas dépasser 1000.")
            double points
    ) {
    }

    public record LimitsConfig(
            @Min(value = 5, message = "Le timeout doit être d'au moins 5 secondes.")
            @Max(value = 300, message = "Le timeout ne peut pas dépasser 300 secondes.")
            int timeoutSeconds,

            @Min(value = 64, message = "La limite mémoire doit être d'au moins 64 Mo.")
            @Max(value = 2048, message = "La limite mémoire ne peut pas dépasser 2048 Mo.")
            int memoryMb,

            boolean network
    ) {
    }
}
