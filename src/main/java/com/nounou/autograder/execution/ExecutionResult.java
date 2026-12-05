package com.nounou.autograder.execution;

import java.time.Duration;

/**
 * Result of executing a test command inside a sandbox.
 */
public record ExecutionResult(
        ExecutionStatus status,
        int exitCode,
        boolean timedOut,
        Duration duration,
        String errorMessage
) {
}
