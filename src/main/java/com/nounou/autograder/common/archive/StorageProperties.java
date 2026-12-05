package com.nounou.autograder.common.archive;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Filesystem locations for persisted test/submission archives and ephemeral execution workspaces.
 */
@ConfigurationProperties(prefix = "autograder")
public record StorageProperties(
        PathHolder workspace,
        PathHolder storage
) {
    public record PathHolder(String baseDir) {
    }
}
