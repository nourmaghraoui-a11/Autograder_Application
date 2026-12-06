package com.nounou.autograder.user.dto;

import com.nounou.autograder.common.validation.Utf8ByteSize;
import com.nounou.autograder.user.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Public registration payload. In production/test, role is ignored and forced to STUDENT;
 * when dev self-role registration is enabled, role may be specified for testing.
 */
public record RegisterRequest(
        @NotBlank(message = "L'adresse e-mail est obligatoire.")
        @Email(message = "L'adresse e-mail n'est pas valide.")
        @Size(max = 255, message = "L'adresse e-mail ne doit pas dépasser 255 caractères.")
        String email,

        @NotBlank(message = "Le mot de passe est obligatoire.")
        @Size(min = 8, message = "Le mot de passe doit contenir au moins 8 caractères.")
        @Utf8ByteSize(max = 72, message = "Le mot de passe ne doit pas dépasser 72 octets.")
        String password,

        @Size(max = 120, message = "Le nom complet ne doit pas dépasser 120 caractères.")
        String fullName,

        Role role
) {
    public RegisterRequest {
        email = email == null ? null : email.trim();
        fullName = (fullName == null || fullName.isBlank()) ? null : fullName.trim();
    }
}
