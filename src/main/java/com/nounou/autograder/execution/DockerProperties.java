package com.nounou.autograder.execution;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Docker sandbox configuration properties.
 */
@ConfigurationProperties(prefix = "autograder.docker")
public record DockerProperties(
        String host,
        String m2Path,
        String user,
        boolean allowNetwork
) {
    public DockerProperties {
        if (host == null || host.isBlank()) {
            host = "unix:///var/run/docker.sock";
        }
        if (user == null || user.isBlank()) {
            user = "1000:1000";
        }
    }
}
