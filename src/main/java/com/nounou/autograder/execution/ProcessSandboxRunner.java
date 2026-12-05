package com.nounou.autograder.execution;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Local {@link ProcessBuilder}-based {@link SandboxRunner} intended for development and fast automated tests.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "autograder.sandbox.mode", havingValue = "process", matchIfMissing = true)
public class ProcessSandboxRunner implements SandboxRunner {

    @Override
    public ExecutionResult execute(ExecutionRequest request) {
        Instant started = Instant.now();
        List<String> command = CommandTokenizer.tokenize(request.config().tests().command());
        int timeoutSeconds = request.config().limits().timeoutSeconds();

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(request.workspaceDir().toFile());
        pb.redirectErrorStream(true);

        Process process = null;
        Thread readerThread = null;
        try {
            process = pb.start();
            Process startedProcess = process;
            readerThread = Thread.ofVirtual().start(() -> readOutput(startedProcess, request));

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                log.warn("Process execution timed out after {}s [submissionId={}]",
                        timeoutSeconds, request.submissionId());
                destroyProcessTree(process);
                joinQuietly(readerThread);
                return new ExecutionResult(
                        ExecutionStatus.TIMEOUT,
                        -1,
                        true,
                        Duration.between(started, Instant.now()),
                        "Temps d'exécution maximal dépassé (" + timeoutSeconds + "s).");
            }

            joinQuietly(readerThread);
            int exitCode = process.exitValue();
            ExecutionStatus status = exitCode == 0 ? ExecutionStatus.COMPLETED : ExecutionStatus.FAILED;
            return new ExecutionResult(status, exitCode, false, Duration.between(started, Instant.now()), null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (process != null) {
                destroyProcessTree(process);
            }
            joinQuietly(readerThread);
            return new ExecutionResult(
                    ExecutionStatus.ERROR,
                    -1,
                    false,
                    Duration.between(started, Instant.now()),
                    "Exécution interrompue.");
        } catch (IOException ex) {
            log.error("Process execution failed [submissionId={}]:", request.submissionId(), ex);
            return new ExecutionResult(
                    ExecutionStatus.ERROR,
                    -1,
                    false,
                    Duration.between(started, Instant.now()),
                    ex.getMessage());
        }
    }

    private void readOutput(Process process, ExecutionRequest request) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (request.logLineConsumer() != null) {
                    request.logLineConsumer().accept(line);
                }
            }
        } catch (IOException ignored) {
        }
    }

    private void destroyProcessTree(Process process) {
        try {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (Exception ignored) {
        }
        process.destroyForcibly();
    }

    private void joinQuietly(Thread thread) {
        if (thread == null) {
            return;
        }
        try {
            thread.join(2000);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
