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
import java.util.function.Supplier;

/**
 * Manages live {@link SseEmitter} subscriptions for submission execution logs,
 * supporting seamless catch-up and reconnection via {@code Last-Event-ID}.
 */
@Slf4j
@Component
public class SseLogBroker {

    private static final long SSE_TIMEOUT_MS = 10 * 60 * 1000L;

    private final Map<Long, Channel> channels = new ConcurrentHashMap<>();

    public record LogEvent(int lineNumber, String content, Instant timestamp) {
    }

    public record BacklogSnapshot(SubmissionStatus status, List<ExecutionLog> backlog) {
    }

    public SseEmitter subscribe(
            Long submissionId,
            int lastEventId,
            List<ExecutionLog> backlog,
            SubmissionStatus currentStatus) {
        return subscribe(submissionId, lastEventId, () -> new BacklogSnapshot(currentStatus, backlog));
    }

    public SseEmitter subscribe(
            Long submissionId,
            int lastEventId,
            Supplier<BacklogSnapshot> snapshotLoader) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        Subscription subscription = new Subscription(emitter, lastEventId);
        Channel channel = channels.computeIfAbsent(submissionId, id -> new Channel());

        synchronized (channel) {
            channel.subscribers.add(subscription);

            Runnable cleanup = () -> removeSubscription(submissionId, channel, subscription);
            emitter.onCompletion(cleanup);
            emitter.onTimeout(() -> {
                cleanup.run();
                emitter.complete();
            });
            emitter.onError(ex -> cleanup.run());

            BacklogSnapshot snapshot = snapshotLoader.get();
            try {
                for (ExecutionLog entry : snapshot.backlog()) {
                    if (entry.getLineNumber() > lastEventId) {
                        sendLogEvent(subscription, entry.getLineNumber(), entry.getContent(), entry.getTimestamp());
                    }
                }
                if (snapshot.status().isTerminal()) {
                    removeSubscriptionLocked(submissionId, channel, subscription);
                    sendStatusAndComplete(emitter, snapshot.status());
                }
            } catch (IOException ex) {
                removeSubscriptionLocked(submissionId, channel, subscription);
                emitter.completeWithError(ex);
            }
        }

        return emitter;
    }

    public void publishLine(Long submissionId, int lineNumber, String content, Instant timestamp) {
        Channel channel = channels.get(submissionId);
        if (channel == null) {
            return;
        }
        synchronized (channel) {
            for (Subscription sub : channel.subscribers) {
                try {
                    sendLogEvent(sub, lineNumber, content, timestamp);
                } catch (IOException ex) {
                    removeSubscriptionLocked(submissionId, channel, sub);
                }
            }
        }
    }

    public void publishCompletion(Long submissionId, SubmissionStatus finalStatus) {
        Channel channel = channels.get(submissionId);
        if (channel == null) {
            return;
        }
        synchronized (channel) {
            List<Subscription> active = List.copyOf(channel.subscribers);
            channel.subscribers.clear();
            channels.remove(submissionId, channel);
            for (Subscription sub : active) {
                try {
                    sendStatusAndComplete(sub.emitter, finalStatus);
                } catch (Exception ignored) {
                }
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

    private void removeSubscription(Long submissionId, Channel channel, Subscription subscription) {
        synchronized (channel) {
            removeSubscriptionLocked(submissionId, channel, subscription);
        }
    }

    private void removeSubscriptionLocked(Long submissionId, Channel channel, Subscription subscription) {
        channel.subscribers.remove(subscription);
        if (channel.subscribers.isEmpty()) {
            channels.remove(submissionId, channel);
        }
    }

    private static final class Channel {
        private final CopyOnWriteArrayList<Subscription> subscribers = new CopyOnWriteArrayList<>();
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
