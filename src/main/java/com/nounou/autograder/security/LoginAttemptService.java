package com.nounou.autograder.security;

import org.springframework.stereotype.Service;

/**
 * Limits consecutive failed login attempts per normalized email + client IP pair.
 */
@Service
public class LoginAttemptService {

    private final AttemptRateLimiter<String> limiter;

    public LoginAttemptService(SecurityProperties securityProperties) {
        SecurityProperties.RateLimit rateLimit = securityProperties.rateLimit();
        this.limiter = new AttemptRateLimiter<>(
                rateLimit.maxAttempts(),
                rateLimit.windowMinutes(),
                rateLimit.maxEntries());
    }

    public boolean isBlocked(String normalizedEmail, String clientIp) {
        return limiter.isBlocked(buildKey(normalizedEmail, clientIp));
    }

    public void recordFailure(String normalizedEmail, String clientIp) {
        limiter.recordFailure(buildKey(normalizedEmail, clientIp));
    }

    public void recordSuccess(String normalizedEmail, String clientIp) {
        limiter.reset(buildKey(normalizedEmail, clientIp));
    }

    private String buildKey(String normalizedEmail, String clientIp) {
        String emailPart = normalizedEmail == null ? "" : normalizedEmail;
        String ipPart = clientIp == null ? "unknown" : clientIp;
        return emailPart + "|" + ipPart;
    }
}
