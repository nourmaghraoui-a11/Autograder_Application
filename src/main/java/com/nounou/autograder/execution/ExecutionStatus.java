package com.nounou.autograder.execution;

/**
 * Outcome status returned by a {@link SandboxRunner}.
 */
public enum ExecutionStatus {
    COMPLETED,
    FAILED,
    TIMEOUT,
    ERROR
}
