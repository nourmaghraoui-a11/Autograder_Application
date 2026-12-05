package com.nounou.autograder.security;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityPropertiesTest {

    private static final String VALID_SECRET = "K9mP3xQ7vL2nR8wZ5yB1cF6hJ4tN0pS9dG2kM7qV3xY8";

    @Test
    void rejectsMissingSecret() {
        SecurityProperties props = propsWithSecret("   ", List.of("http://localhost:3000"));
        assertThatThrownBy(props::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("missing");
    }

    @Test
    void rejectsSecretShorterThan256Bits() {
        SecurityProperties props = propsWithSecret("short-key-under-32-bytes", List.of("http://localhost:3000"));
        assertThatThrownBy(props::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("256 bits");
    }

    @Test
    void rejectsPlaceholderOrWeakSecrets() {
        SecurityProperties exampleSecret = propsWithSecret(
                "REPLACE_WITH_OPENSSL_RAND_BASE64_48", List.of("http://localhost:3000"));
        assertThatThrownBy(exampleSecret::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("insecure");

        SecurityProperties changeme = propsWithSecret(
                "changeme-please-this-is-32-bytes-long", List.of("http://localhost:3000"));
        assertThatThrownBy(changeme::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("insecure");
    }

    @Test
    void rejectsWildcardCorsOrigin() {
        SecurityProperties props = propsWithSecret(VALID_SECRET, List.of("*"));
        assertThatThrownBy(props::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Wildcard");
    }

    @Test
    void acceptsStrongSecretAndExplicitCorsOrigins() {
        SecurityProperties props = propsWithSecret(VALID_SECRET, List.of("http://localhost:3000"));
        assertThatCode(props::validate).doesNotThrowAnyException();
    }

    private SecurityProperties propsWithSecret(String secret, List<String> origins) {
        return new SecurityProperties(
                new SecurityProperties.Jwt(secret, 30, "autograder-api", "autograder-clients"),
                new SecurityProperties.RateLimit(5, 15, 1000),
                List.of(),
                new SecurityProperties.Cors(origins));
    }
}
