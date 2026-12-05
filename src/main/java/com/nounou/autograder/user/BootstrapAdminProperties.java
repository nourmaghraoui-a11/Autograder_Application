package com.nounou.autograder.user;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Environment-driven properties for initial administrator provisioning on first startup.
 */
@ConfigurationProperties(prefix = "autograder.bootstrap-admin")
public record BootstrapAdminProperties(
        String email,
        String password
) {
}
