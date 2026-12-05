package com.nounou.autograder.execution;

/**
 * Abstraction for executing student submissions and hidden tests inside an isolated environment
 * (e.g., Docker container or local ProcessBuilder for dev/testing).
 */
public interface SandboxRunner {

    ExecutionResult execute(ExecutionRequest request);
}
