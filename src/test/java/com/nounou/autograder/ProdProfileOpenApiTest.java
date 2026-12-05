package com.nounou.autograder;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "autograder.security.jwt.secret=9b4f8c2a7e1d6053a9c4b2e8f1d7036a5c9e2b4d8f1a6037c5e9b2d4f8a1036e"
        }
)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("prod")
class ProdProfileOpenApiTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void swaggerAndApiDocsAreDisabledInProdProfile() {
        ResponseEntity<String> apiDocs = restTemplate.getForEntity("/v3/api-docs", String.class);
        assertThat(apiDocs.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<String> swaggerUi = restTemplate.getForEntity("/swagger-ui.html", String.class);
        assertThat(swaggerUi.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
