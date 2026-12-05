package com.nounou.autograder.assignment;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.nounou.autograder.common.exception.BusinessRuleException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Safely parses and strictly validates assignment YAML configurations.
 */
@Component
public class AssignmentConfigParser {

    private static final int MAX_YAML_CHARS = 65_536;
    private static final List<String> FORBIDDEN_SHELL_TOKENS = List.of(";", "&&", "||", "|", "`", "$(", ">", "<", "\n", "\r");

    private final YAMLMapper yamlMapper;
    private final Validator validator;

    public AssignmentConfigParser(Validator validator) {
        this.validator = validator;
        LoaderOptions loaderOptions = new LoaderOptions();
        loaderOptions.setMaxAliasesForCollections(10);
        loaderOptions.setAllowRecursiveKeys(false);
        loaderOptions.setCodePointLimit(MAX_YAML_CHARS);

        YAMLFactory yamlFactory = YAMLFactory.builder()
                .loaderOptions(loaderOptions)
                .build();
        this.yamlMapper = YAMLMapper.builder(yamlFactory)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true)
                .build();
    }

    public AssignmentConfig parseAndValidate(String rawYaml) {
        if (rawYaml == null || rawYaml.isBlank()) {
            throw new BusinessRuleException("La configuration YAML du devoir est obligatoire.");
        }
        if (rawYaml.length() > MAX_YAML_CHARS) {
            throw new BusinessRuleException("La configuration YAML dépasse la taille maximale autorisée.");
        }

        AssignmentConfig config;
        try {
            config = yamlMapper.readValue(rawYaml, AssignmentConfig.class);
        } catch (Exception ex) {
            throw new BusinessRuleException("Configuration YAML invalide ou mal formée : " + ex.getMessage());
        }

        if (config == null) {
            throw new BusinessRuleException("La configuration YAML ne peut pas être vide.");
        }

        Set<ConstraintViolation<AssignmentConfig>> violations = validator.validate(config);
        if (!violations.isEmpty()) {
            String details = violations.stream()
                    .map(ConstraintViolation::getMessage)
                    .sorted()
                    .collect(Collectors.joining(" "));
            throw new BusinessRuleException("Configuration YAML invalide : " + details);
        }

        validateSemanticRules(config);
        return config;
    }

    private void validateSemanticRules(AssignmentConfig config) {
        String command = config.tests().command();
        for (String forbidden : FORBIDDEN_SHELL_TOKENS) {
            if (command.contains(forbidden)) {
                throw new BusinessRuleException(
                        "La commande de test contient des opérateurs shell interdits ('" + forbidden + "').");
            }
        }

        String reportsDir = config.tests().reportsDir().trim();
        if (reportsDir.startsWith("/") || reportsDir.contains("\\") || reportsDir.contains("..")) {
            throw new BusinessRuleException(
                    "Le chemin 'tests.reportsDir' doit être un chemin relatif sûr.");
        }

        Set<String> seenTests = new HashSet<>();
        for (AssignmentConfig.GradingRule rule : config.grading()) {
            String normalizedName = rule.test().trim();
            if (!seenTests.add(normalizedName)) {
                throw new BusinessRuleException(
                        "Le test '" + normalizedName + "' est défini en double dans la section 'grading'.");
            }
        }
    }
}
