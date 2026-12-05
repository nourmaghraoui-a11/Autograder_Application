package com.nounou.autograder.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * Login request payload.
 */
public record LoginRequest(
        @NotBlank(message = "L'adresse e-mail est obligatoire.")
        @Email(message = "L'adresse e-mail n'est pas valide.")
        String email,

        @NotBlank(message = "Le mot de passe est obligatoire.")
        String password
) {
    public LoginRequest {
        email = email == null ? null : email.trim();
    }
}
