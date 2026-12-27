package com.lunarsea.account.security;

import com.lunarsea.common.exception.TooManyRequestsException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight in-memory sliding-window rate limiter protecting PBKDF2-backed
 * authentication endpoints from brute-force and CPU-exhaustion bursts.
 */
@Component
public class AuthRateLimiter {

    private static final int MAX_TRACKED_KEYS = 4096;

    private final boolean enabled;
    private final int maxAttempts;
    private final long windowMillis;
    private final ConcurrentHashMap<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    public AuthRateLimiter(
            @Value("${app.auth.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.auth.rate-limit.max-attempts:30}") int maxAttempts,
            @Value("${app.auth.rate-limit.window-seconds:60}") long windowSeconds
    ) {
        this.enabled = enabled;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.windowMillis = Duration.ofSeconds(Math.max(1, windowSeconds)).toMillis();
    }

    public void check(String action, HttpServletRequest request) {
        if (!enabled) {
            return;
        }
        String client = resolveClientKey(request);
        String key = action + ":" + client;
        long now = System.currentTimeMillis();
        long cutoff = now - windowMillis;

        if (buckets.size() > MAX_TRACKED_KEYS) {
            prune(cutoff);
        }

        Deque<Long> timestamps = buckets.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() < cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxAttempts) {
                throw new TooManyRequestsException("请求过于频繁，请稍后再试");
            }
            timestamps.addLast(now);
        }
    }

    private void prune(long cutoff) {
        buckets.forEach((key, timestamps) -> {
            synchronized (timestamps) {
                while (!timestamps.isEmpty() && timestamps.peekFirst() < cutoff) {
                    timestamps.pollFirst();
                }
                if (timestamps.isEmpty()) {
                    buckets.remove(key, timestamps);
                }
            }
        });
    }

    private static String resolveClientKey(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
