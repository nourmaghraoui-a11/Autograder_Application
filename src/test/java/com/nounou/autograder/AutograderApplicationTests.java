package com.nounou.autograder;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class AutograderApplicationTests {

    @Autowired
    private Flyway flyway;

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void contextLoadsAndFlywayAppliesMigrations() {
        MigrationInfo[] applied = flyway.info().applied();
        assertThat(applied).hasSizeGreaterThanOrEqualTo(2);
        assertThat(Arrays.stream(applied).map(m -> m.getVersion().getVersion()))
                .contains("0", "1");
    }

    @Test
    void actuatorExposesOnlyHealthAndInfo() {
        ResponseEntity<String> health = restTemplate.getForEntity("/actuator/health", String.class);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).contains("UP");

        ResponseEntity<String> info = restTemplate.getForEntity("/actuator/info", String.class);
        assertThat(info.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Unauthenticated requests to any non-permitted route must be rejected with 401
        ResponseEntity<String> envUnauth = restTemplate.getForEntity("/actuator/env", String.class);
        assertThat(envUnauth.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Register a user to obtain a valid token and verify /actuator/env and /actuator/beans are not exposed (404)
        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        ResponseEntity<java.util.Map> reg = restTemplate.postForEntity(
                "/api/auth/register",
                new HttpEntity<>("{\"email\":\"actuator-check@example.com\",\"password\":\"StrongPass123!\"}", jsonHeaders),
                java.util.Map.class);
        assertThat(reg.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String token = (String) reg.getBody().get("accessToken");

        HttpHeaders authHeaders = new HttpHeaders();
        authHeaders.setBearerAuth(token);
        ResponseEntity<String> env = restTemplate.exchange(
                "/actuator/env", HttpMethod.GET, new HttpEntity<>(authHeaders), String.class);
        assertThat(env.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<String> beans = restTemplate.exchange(
                "/actuator/beans", HttpMethod.GET, new HttpEntity<>(authHeaders), String.class);
        assertThat(beans.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void openApiDocsEndpointIsAvailable() {
        ResponseEntity<String> apiDocs = restTemplate.getForEntity("/v3/api-docs", String.class);
        assertThat(apiDocs.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(apiDocs.getBody()).contains("Autograder Platform API");
    }
}
