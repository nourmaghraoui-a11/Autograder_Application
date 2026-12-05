package com.nounou.autograder.security;

import org.springframework.stereotype.Service;

/**
 * Limits consecutive failed course-join attempts per authenticated user to prevent joinCode brute-forcing.
 */
@Service
public class JoinAttemptService {

    private final AttemptRateLimiter<Long> limiter;

    public JoinAttemptService(SecurityProperties securityProperties) {
        SecurityProperties.RateLimit rateLimit = securityProperties.rateLimit();
        this.limiter = new AttemptRateLimiter<>(
                rateLimit.maxAttempts(),
                rateLimit.windowMinutes(),
                rateLimit.maxEntries());
    }

    public boolean isBlocked(Long userId) {
        return limiter.isBlocked(userId);
    }

    public void recordFailure(Long userId) {
        limiter.recordFailure(userId);
    }

    public void recordSuccess(Long userId) {
        limiter.reset(userId);
    }
}
