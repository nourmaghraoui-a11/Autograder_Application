package com.nounou.autograder.user.dto;

/**
 * Authentication response containing a short-lived Bearer JWT token and user profile.
 */
public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        UserResponse user
) {
}
