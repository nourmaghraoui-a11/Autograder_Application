package com.nounou.autograder.assignment;

import com.nounou.autograder.common.exception.BusinessRuleException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssignmentConfigParserTest {

    private AssignmentConfigParser parser;

    @BeforeEach
    void setUp() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        parser = new AssignmentConfigParser(validator);
    }

    @Test
    void parsesValidYamlConfig() {
        String yaml = """
                language: java
                image: maven:3.9-eclipse-temurin-21
                tests:
                  command: mvn -o -q test
                  reportsDir: target/surefire-reports
                grading:
                  - test: testAddition
                    points: 2
                  - test: testDivisionParZero
                    points: 3
                limits:
                  timeoutSeconds: 30
                  memoryMb: 256
                  network: false
                """;

        AssignmentConfig config = parser.parseAndValidate(yaml);
        assertThat(config.language()).isEqualTo("java");
        assertThat(config.grading()).hasSize(2);
        assertThat(config.totalMaxScore()).isEqualTo(5.0);
        assertThat(config.limits().network()).isFalse();
    }

    @Test
    void rejectsNonPositivePoints() {
        String yaml = """
                language: java
                image: maven:3.9-eclipse-temurin-21
                tests:
                  command: mvn -o -q test
                  reportsDir: target/surefire-reports
                grading:
                  - test: testAddition
                    points: 0
                limits:
                  timeoutSeconds: 30
                  memoryMb: 256
                  network: false
                """;

        assertThatThrownBy(() -> parser.parseAndValidate(yaml))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("points");
    }

    @Test
    void rejectsOutOfBoundsTimeoutAndMemory() {
        String tooFastTimeout = """
                language: java
                image: maven:3.9-eclipse-temurin-21
                tests:
                  command: mvn -o -q test
                  reportsDir: target/surefire-reports
                grading:
                  - test: testAddition
                    points: 2
                limits:
                  timeoutSeconds: 2
                  memoryMb: 256
                  network: false
                """;
        assertThatThrownBy(() -> parser.parseAndValidate(tooFastTimeout))
                .isInstanceOf(BusinessRuleException.class);

        String tooMuchMemory = """
                language: java
                image: maven:3.9-eclipse-temurin-21
                tests:
                  command: mvn -o -q test
                  reportsDir: target/surefire-reports
                grading:
                  - test: testAddition
                    points: 2
                limits:
                  timeoutSeconds: 30
                  memoryMb: 8192
                  network: false
                """;
        assertThatThrownBy(() -> parser.parseAndValidate(tooMuchMemory))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void rejectsDuplicateGradingTestsShellInjectionAndUnsafeReportsDir() {
        String duplicateTests = """
                language: java
                image: maven:3.9-eclipse-temurin-21
                tests:
                  command: mvn -o -q test
                  reportsDir: target/surefire-reports
                grading:
                  - test: testAddition
                    points: 2
                  - test: testAddition
                    points: 3
                limits:
                  timeoutSeconds: 30
                  memoryMb: 256
                  network: false
                """;
        assertThatThrownBy(() -> parser.parseAndValidate(duplicateTests))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("double");

        String shellInjection = """
                language: java
                image: maven:3.9-eclipse-temurin-21
                tests:
                  command: mvn test && rm -rf /
                  reportsDir: target/surefire-reports
                grading:
                  - test: testAddition
                    points: 2
                limits:
                  timeoutSeconds: 30
                  memoryMb: 256
                  network: false
                """;
        assertThatThrownBy(() -> parser.parseAndValidate(shellInjection))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("shell");

        String traversalReportsDir = """
                language: java
                image: maven:3.9-eclipse-temurin-21
                tests:
                  command: mvn -o -q test
                  reportsDir: ../outside
                grading:
                  - test: testAddition
                    points: 2
                limits:
                  timeoutSeconds: 30
                  memoryMb: 256
                  network: false
                """;
        assertThatThrownBy(() -> parser.parseAndValidate(traversalReportsDir))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("reportsDir");
    }
}
