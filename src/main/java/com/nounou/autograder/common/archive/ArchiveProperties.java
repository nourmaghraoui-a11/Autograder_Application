package com.nounou.autograder.common.archive;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Security bounds applied when validating and extracting uploaded ZIP archives.
 */
@ConfigurationProperties(prefix = "autograder.archive")
public record ArchiveProperties(
        long maxCompressedBytes,
        long maxUncompressedBytes,
        int maxEntries,
        double maxCompressionRatio
) {
    public ArchiveProperties {
        if (maxCompressedBytes <= 0) {
            maxCompressedBytes = 20L * 1024 * 1024;
        }
        if (maxUncompressedBytes <= 0) {
            maxUncompressedBytes = 50L * 1024 * 1024;
        }
        if (maxEntries <= 0) {
            maxEntries = 500;
        }
        if (maxCompressionRatio <= 0) {
            maxCompressionRatio = 100.0;
        }
    }
}
