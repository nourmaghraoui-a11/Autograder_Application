package com.nounou.autograder.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LoginAttemptServiceTest {

    @Test
    void blocksEmailIpPairAfterMaxAttemptsAndResetsOnSuccess() {
        SecurityProperties props = new SecurityProperties(
                new SecurityProperties.Jwt("9b4f8c2a7e1d6053a9c4b2e8f1d7036a5c9e2b4d8f1a6037c5e9b2d4f8a1036e", 30, "iss", "aud"),
                new SecurityProperties.RateLimit(3, 15, 100),
                List.of(),
                new SecurityProperties.Cors(List.of()));

        LoginAttemptService service = new LoginAttemptService(props);

        service.recordFailure("alice@example.com", "10.0.0.1");
        service.recordFailure("alice@example.com", "10.0.0.1");
        assertThat(service.isBlocked("alice@example.com", "10.0.0.1")).isFalse();

        service.recordFailure("alice@example.com", "10.0.0.1");
        assertThat(service.isBlocked("alice@example.com", "10.0.0.1")).isTrue();
        // Other IPs or emails remain unblocked
        assertThat(service.isBlocked("alice@example.com", "10.0.0.2")).isFalse();
        assertThat(service.isBlocked("bob@example.com", "10.0.0.1")).isFalse();

        service.recordSuccess("alice@example.com", "10.0.0.1");
        assertThat(service.isBlocked("alice@example.com", "10.0.0.1")).isFalse();
    }

    @Test
    void clientIpResolverIgnoresXForwardedForUnlessTrustedProxy() {
        SecurityProperties untrustedProps = new SecurityProperties(
                new SecurityProperties.Jwt("9b4f8c2a7e1d6053a9c4b2e8f1d7036a5c9e2b4d8f1a6037c5e9b2d4f8a1036e", 30, "iss", "aud"),
                new SecurityProperties.RateLimit(5, 15, 100),
                List.of("10.0.0.10"),
                new SecurityProperties.Cors(List.of()));
        ClientIpResolver resolver = new ClientIpResolver(untrustedProps);

        MockHttpServletRequest directRequest = new MockHttpServletRequest();
        directRequest.setRemoteAddr("192.168.1.50");
        directRequest.addHeader("X-Forwarded-For", "1.2.3.4");
        assertThat(resolver.resolve(directRequest)).isEqualTo("192.168.1.50");

        MockHttpServletRequest proxiedRequest = new MockHttpServletRequest();
        proxiedRequest.setRemoteAddr("10.0.0.10");
        proxiedRequest.addHeader("X-Forwarded-For", "203.0.113.5, 10.0.0.10");
        assertThat(resolver.resolve(proxiedRequest)).isEqualTo("203.0.113.5");
    }
}
