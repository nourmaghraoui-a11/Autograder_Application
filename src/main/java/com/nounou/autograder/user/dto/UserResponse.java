package com.nounou.autograder.user.dto;

import com.nounou.autograder.user.Role;
import com.nounou.autograder.user.User;

import java.time.Instant;

/**
 * Public user representation (never exposes password hashes).
 */
public record UserResponse(
        Long id,
        String email,
        String fullName,
        Role role,
        Instant createdAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getCreatedAt()
        );
    }
}
