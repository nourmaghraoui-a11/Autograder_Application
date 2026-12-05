package com.nounou.autograder.security;

import com.nounou.autograder.user.Role;
import com.nounou.autograder.user.User;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private static final String SECRET = "9b4f8c2a7e1d6053a9c4b2e8f1d7036a5c9e2b4d8f1a6037c5e9b2d4f8a1036e";
    private static final String ISSUER = "autograder-api";
    private static final String AUDIENCE = "autograder-clients";

    private JwtService jwtService;
    private SecretKey secretKey;

    @BeforeEach
    void setUp() {
        SecurityProperties props = new SecurityProperties(
                new SecurityProperties.Jwt(SECRET, 30, ISSUER, AUDIENCE),
                new SecurityProperties.RateLimit(5, 15, 1000),
                List.of(),
                new SecurityProperties.Cors(List.of("http://localhost:3000")));
        jwtService = new JwtService(props);
        secretKey = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void generatesAndValidatesHs256Token() {
        User user = sampleUser(42L);
        String token = jwtService.generateToken(user);

        assertThat(jwtService.parseAndValidateUserId(token)).contains(42L);
    }

    @Test
    void rejectsExpiredToken() {
        Instant past = Instant.now().minus(5, ChronoUnit.MINUTES);
        String expired = Jwts.builder()
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject("42")
                .issuedAt(Date.from(past.minus(30, ChronoUnit.MINUTES)))
                .expiration(Date.from(past))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();

        assertThat(jwtService.parseAndValidateUserId(expired)).isEmpty();
    }

    @Test
    void rejectsTamperedToken() {
        String token = jwtService.generateToken(sampleUser(42L));
        String[] parts = token.split("\\.");
        String tamperedSig = parts[2].substring(0, parts[2].length() - 2) + "XX";
        String tampered = parts[0] + "." + parts[1] + "." + tamperedSig;

        assertThat(jwtService.parseAndValidateUserId(tampered)).isEmpty();
    }

    @Test
    void rejectsAlgNoneToken() {
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        long exp = Instant.now().plus(30, ChronoUnit.MINUTES).getEpochSecond();
        String payloadJson = String.format(
                "{\"iss\":\"%s\",\"aud\":\"%s\",\"sub\":\"42\",\"exp\":%d}", ISSUER, AUDIENCE, exp);
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String unsignedToken = header + "." + payload + ".";

        assertThat(jwtService.parseAndValidateUserId(unsignedToken)).isEmpty();
    }

    @Test
    void rejectsHs384TokenEvenWithValidSignature() {
        String hs384Token = Jwts.builder()
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject("42")
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plus(30, ChronoUnit.MINUTES)))
                .signWith(secretKey, Jwts.SIG.HS384)
                .compact();

        assertThat(jwtService.parseAndValidateUserId(hs384Token)).isEmpty();
    }

    @Test
    void rejectsTokenWithoutExpirationClaim() {
        String noExpToken = Jwts.builder()
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject("42")
                .issuedAt(new Date())
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();

        assertThat(jwtService.parseAndValidateUserId(noExpToken)).isEmpty();
    }

    @Test
    void rejectsWrongIssuerOrAudience() {
        String wrongIssuer = Jwts.builder()
                .issuer("other-issuer")
                .audience().add(AUDIENCE).and()
                .subject("42")
                .expiration(Date.from(Instant.now().plus(30, ChronoUnit.MINUTES)))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
        assertThat(jwtService.parseAndValidateUserId(wrongIssuer)).isEmpty();

        String wrongAudience = Jwts.builder()
                .issuer(ISSUER)
                .audience().add("other-audience").and()
                .subject("42")
                .expiration(Date.from(Instant.now().plus(30, ChronoUnit.MINUTES)))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
        assertThat(jwtService.parseAndValidateUserId(wrongAudience)).isEmpty();
    }

    private User sampleUser(Long id) {
        User user = new User();
        user.setId(id);
        user.setEmail("student@example.com");
        user.setRole(Role.STUDENT);
        return user;
    }
}
