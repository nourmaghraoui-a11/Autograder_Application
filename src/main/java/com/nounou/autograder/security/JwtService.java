package com.nounou.autograder.security;

import com.nounou.autograder.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Optional;

/**
 * Generates and strictly validates HS256 JWT access tokens.
 */
@Slf4j
@Service
public class JwtService {

    private static final String REQUIRED_ALGORITHM = Jwts.SIG.HS256.getId();

    private final SecurityProperties.Jwt jwtProperties;
    private final SecretKey secretKey;

    public JwtService(SecurityProperties securityProperties) {
        this.jwtProperties = securityProperties.jwt();
        this.secretKey = Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(jwtProperties.expirationMinutes(), ChronoUnit.MINUTES);
        return Jwts.builder()
                .header().type("JWT").and()
                .issuer(jwtProperties.issuer())
                .audience().add(jwtProperties.audience()).and()
                .subject(String.valueOf(user.getId()))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }

    public long getExpirationSeconds() {
        return jwtProperties.expirationMinutes() * 60L;
    }

    /**
     * Parses and validates the token signature (strictly HS256), issuer, audience,
     * mandatory expiration claim, and numeric user id subject.
     */
    public Optional<Long> parseAndValidateUserId(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Jws<Claims> jws = Jwts.parser()
                    .verifyWith(secretKey)
                    .requireIssuer(jwtProperties.issuer())
                    .requireAudience(jwtProperties.audience())
                    .build()
                    .parseSignedClaims(token);

            String alg = jws.getHeader().getAlgorithm();
            if (!REQUIRED_ALGORITHM.equals(alg)) {
                log.warn("Rejected JWT with unexpected algorithm: {}", alg);
                return Optional.empty();
            }

            Claims claims = jws.getPayload();
            if (claims.getExpiration() == null) {
                log.warn("Rejected JWT missing mandatory exp claim");
                return Optional.empty();
            }

            String subject = claims.getSubject();
            if (subject == null || subject.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(Long.parseLong(subject));
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Invalid JWT rejected: {}", ex.getMessage());
            return Optional.empty();
        }
    }
}
