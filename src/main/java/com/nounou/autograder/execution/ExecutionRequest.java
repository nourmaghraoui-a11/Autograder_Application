package com.nounou.autograder.execution;

import com.nounou.autograder.assignment.AssignmentConfig;

import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Input parameters for executing a submission inside an isolated sandbox.
 */
public record ExecutionRequest(
        Long submissionId,
        Path workspaceDir,
        AssignmentConfig config,
        Consumer<String> logLineConsumer
) {
}
