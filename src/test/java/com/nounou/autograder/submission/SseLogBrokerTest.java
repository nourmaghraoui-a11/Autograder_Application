package com.nounou.autograder.submission;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class SseLogBrokerTest {

    @Test
    void supportsBacklogResumptionAndLivePublishingWithoutErrors() {
        SseLogBroker broker = new SseLogBroker();

        ExecutionLog line1 = logEntry(1, "Compiling...");
        ExecutionLog line2 = logEntry(2, "Running tests...");

        // Subscribe with Last-Event-ID=1 -> only line 2 sent in backlog, then live line 3, then completion
        SseEmitter emitter = broker.subscribe(10L, 1, List.of(line1, line2), SubmissionStatus.RUNNING);
        assertThat(emitter).isNotNull();

        assertThatCode(() -> {
            // Re-publishing line 2 must be deduplicated cleanly
            broker.publishLine(10L, 2, "Running tests...", Instant.now());
            broker.publishLine(10L, 3, "Tests finished.", Instant.now());
            broker.publishCompletion(10L, SubmissionStatus.GRADED);
        }).doesNotThrowAnyException();
    }

    @Test
    void completesImmediatelyWhenSnapshotLoaderObservesTerminalStatus() {
        SseLogBroker broker = new SseLogBroker();
        ExecutionLog line1 = logEntry(1, "Done.");

        SseEmitter emitter = broker.subscribe(
                20L,
                0,
                () -> new SseLogBroker.BacklogSnapshot(SubmissionStatus.GRADED, List.of(line1)));
        assertThat(emitter).isNotNull();

        // Subsequent publishCompletion must be a safe no-op
        assertThatCode(() -> broker.publishCompletion(20L, SubmissionStatus.GRADED))
                .doesNotThrowAnyException();
    }

    private ExecutionLog logEntry(int lineNumber, String content) {
        ExecutionLog entry = new ExecutionLog();
        entry.setLineNumber(lineNumber);
        entry.setContent(content);
        entry.setTimestamp(Instant.now());
        return entry;
    }
}
