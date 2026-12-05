package com.nounou.autograder.submission;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages live {@link SseEmitter} subscriptions for submission execution logs,
 * supporting seamless catch-up and reconnection via {@code Last-Event-ID}.
 */
@Slf4j
@Component
public class SseLogBroker {

    private static final long SSE_TIMEOUT_MS = 10 * 60 * 1000L;

    private final Map<Long, CopyOnWriteArrayList<Subscription>> subscribers = new ConcurrentHashMap<>();

    public record LogEvent(int lineNumber, String content, Instant timestamp) {
    }

    public SseEmitter subscribe(
            Long submissionId,
            int lastEventId,
            List<ExecutionLog> backlog,
            SubmissionStatus currentStatus) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        Subscription subscription = new Subscription(emitter, lastEventId);

        if (!currentStatus.isTerminal()) {
            CopyOnWriteArrayList<Subscription> list = subscribers.computeIfAbsent(
                    submissionId, id -> new CopyOnWriteArrayList<>());
            list.add(subscription);

            Runnable cleanup = () -> removeSubscription(submissionId, subscription);
            emitter.onCompletion(cleanup);
            emitter.onTimeout(() -> {
                cleanup.run();
                emitter.complete();
            });
            emitter.onError(ex -> cleanup.run());
        }

        try {
            for (ExecutionLog entry : backlog) {
                if (entry.getLineNumber() > lastEventId) {
                    sendLogEvent(subscription, entry.getLineNumber(), entry.getContent(), entry.getTimestamp());
                }
            }
            if (currentStatus.isTerminal()) {
                sendStatusAndComplete(emitter, currentStatus);
            }
        } catch (IOException ex) {
            removeSubscription(submissionId, subscription);
            emitter.completeWithError(ex);
        }

        return emitter;
    }

    public void publishLine(Long submissionId, int lineNumber, String content, Instant timestamp) {
        List<Subscription> list = subscribers.get(submissionId);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (Subscription sub : list) {
            try {
                sendLogEvent(sub, lineNumber, content, timestamp);
            } catch (IOException ex) {
                removeSubscription(submissionId, sub);
            }
        }
    }

    public void publishCompletion(Long submissionId, SubmissionStatus finalStatus) {
        List<Subscription> list = subscribers.remove(submissionId);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (Subscription sub : list) {
            try {
                sendStatusAndComplete(sub.emitter, finalStatus);
            } catch (Exception ignored) {
            }
        }
    }

    private void sendLogEvent(Subscription sub, int lineNumber, String content, Instant timestamp) throws IOException {
        synchronized (sub) {
            if (lineNumber <= sub.lastSentLine.get()) {
                return;
            }
            sub.emitter.send(SseEmitter.event()
                    .id(String.valueOf(lineNumber))
                    .name("log")
                    .data(new LogEvent(lineNumber, content, timestamp), MediaType.APPLICATION_JSON));
            sub.lastSentLine.set(lineNumber);
        }
    }

    private void sendStatusAndComplete(SseEmitter emitter, SubmissionStatus status) throws IOException {
        emitter.send(SseEmitter.event()
                .name("status")
                .data(Map.of("status", status.name()), MediaType.APPLICATION_JSON));
        emitter.complete();
    }

    private void removeSubscription(Long submissionId, Subscription subscription) {
        CopyOnWriteArrayList<Subscription> list = subscribers.get(submissionId);
        if (list != null) {
            list.remove(subscription);
            if (list.isEmpty()) {
                subscribers.remove(submissionId, list);
            }
        }
    }

    private static final class Subscription {
        private final SseEmitter emitter;
        private final AtomicInteger lastSentLine;

        private Subscription(SseEmitter emitter, int initialLastLine) {
            this.emitter = emitter;
            this.lastSentLine = new AtomicInteger(initialLastLine);
        }
    }
}
