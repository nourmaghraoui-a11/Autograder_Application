package com.nounou.autograder.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded, time-expiring failed-attempt tracker backed by Caffeine.
 */
public class AttemptRateLimiter<K> {

    private final int maxAttempts;
    private final Cache<K, AtomicInteger> cache;

    public AttemptRateLimiter(int maxAttempts, long windowMinutes, long maxEntries) {
        this.maxAttempts = maxAttempts;
        this.cache = Caffeine.newBuilder()
                .maximumSize(maxEntries)
                .expireAfterWrite(windowMinutes, TimeUnit.MINUTES)
                .build();
    }

    public boolean isBlocked(K key) {
        AtomicInteger counter = cache.getIfPresent(key);
        return counter != null && counter.get() >= maxAttempts;
    }

    public void recordFailure(K key) {
        AtomicInteger counter = cache.get(key, k -> new AtomicInteger(0));
        if (counter != null) {
            counter.incrementAndGet();
        }
    }

    public void reset(K key) {
        cache.invalidate(key);
    }
}
