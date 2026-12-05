package com.nounou.autograder.security;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Security configuration properties validated strictly at application startup.
 */
@ConfigurationProperties(prefix = "autograder.security")
public record SecurityProperties(
        Jwt jwt,
        RateLimit rateLimit,
        List<String> trustedProxies,
        Cors cors
) {

    private static final int MIN_JWT_SECRET_BYTES = 32; // 256 bits
    private static final Set<String> FORBIDDEN_SECRET_PATTERNS = Set.of(
            "changeme",
            "change_me",
            "replace_with",
            "openssl_rand",
            "secret",
            "example",
            "default",
            "password",
            "123456"
    );

    public SecurityProperties {
        trustedProxies = trustedProxies == null ? List.of() : List.copyOf(trustedProxies);
    }

    @PostConstruct
    void validate() {
        validateJwt(jwt);
        validateCors(cors);
    }

    private void validateJwt(Jwt jwt) {
        if (jwt == null || jwt.secret() == null || jwt.secret().isBlank()) {
            throw new IllegalStateException(
                    "JWT_SECRET is missing. Set a strong secret (>= 256 bits) via the JWT_SECRET environment variable.");
        }
        byte[] secretBytes = jwt.secret().getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MIN_JWT_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET is too short (" + (secretBytes.length * 8) + " bits). Minimum required is 256 bits (32 bytes).");
        }
        String lower = jwt.secret().toLowerCase(Locale.ROOT);
        for (String forbidden : FORBIDDEN_SECRET_PATTERNS) {
            if (lower.contains(forbidden)) {
                throw new IllegalStateException(
                        "JWT_SECRET uses an insecure or placeholder value. Generate a random secret (e.g. openssl rand -base64 48).");
            }
        }
        long distinctChars = jwt.secret().chars().distinct().count();
        if (distinctChars < 10) {
            throw new IllegalStateException(
                    "JWT_SECRET has insufficient entropy. Generate a random secret (e.g. openssl rand -base64 48).");
        }
        if (jwt.expirationMinutes() <= 0) {
            throw new IllegalStateException("JWT expiration-minutes must be positive.");
        }
        if (jwt.issuer() == null || jwt.issuer().isBlank()) {
            throw new IllegalStateException("JWT issuer must not be blank.");
        }
        if (jwt.audience() == null || jwt.audience().isBlank()) {
            throw new IllegalStateException("JWT audience must not be blank.");
        }
    }

    private void validateCors(Cors cors) {
        if (cors == null || cors.allowedOrigins() == null) {
            return;
        }
        for (String origin : cors.allowedOrigins()) {
            if ("*".equals(origin.trim())) {
                throw new IllegalStateException("Wildcard '*' is forbidden in CORS allowed-origins.");
            }
        }
    }

    public record Jwt(
            String secret,
            long expirationMinutes,
            String issuer,
            String audience
    ) {
    }

    public record RateLimit(
            int maxAttempts,
            long windowMinutes,
            long maxEntries
    ) {
        public RateLimit {
            if (maxAttempts <= 0) {
                maxAttempts = 5;
            }
            if (windowMinutes <= 0) {
                windowMinutes = 15;
            }
            if (maxEntries <= 0) {
                maxEntries = 10_000;
            }
        }
    }

    public record Cors(List<String> allowedOrigins) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }
}
