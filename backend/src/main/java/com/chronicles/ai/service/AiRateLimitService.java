package com.chronicles.ai.service;

import com.chronicles.ai.AiErrorCodes;
import com.chronicles.ai.config.AiProperties;
import com.chronicles.exception.RateLimitedActionException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Rate limiter em memória (janela deslizante de 60s) por usuário autenticado para o proxy stateless de IA.
 * Usa {@link Clock} injetado para testes determinísticos (regra 15 do AGENTS.md) e expurgo lazy para limitar uso de RAM.
 */
@Service
public class AiRateLimitService {

    public enum Action {
        ASSIST,
        TEST
    }

    private static final Duration WINDOW = Duration.ofSeconds(60);
    private static final int CLEANUP_EVERY_N_CALLS = 256;

    private final Clock clock;
    private final AiProperties properties;
    private final ConcurrentHashMap<String, Deque<Instant>> buckets = new ConcurrentHashMap<>();
    private final AtomicInteger callCounter = new AtomicInteger(0);

    public AiRateLimitService(Clock clock, AiProperties properties) {
        this.clock = clock;
        this.properties = properties;
    }

    public void checkAndRecord(UUID userId, Action action) {
        if (userId == null) {
            return;
        }
        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW);
        int maxRequests = action == Action.TEST
                ? properties.getTestMaxPerMinute()
                : properties.getAssistMaxPerMinute();

        String key = action.name() + ":" + userId;
        Deque<Instant> timestamps = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());

        synchronized (timestamps) {
            while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                Instant oldest = timestamps.peekFirst();
                long retryAfter = oldest != null
                        ? Math.max(1L, Duration.between(now, oldest.plus(WINDOW)).getSeconds() + 1L)
                        : 60L;
                throw new RateLimitedActionException(
                        "Muitas solicitações ao assistente de IA. Aguarde alguns segundos antes de tentar novamente.",
                        retryAfter,
                        AiErrorCodes.RATE_LIMITED
                );
            }
            timestamps.addLast(now);
        }

        if ((callCounter.incrementAndGet() % CLEANUP_EVERY_N_CALLS) == 0) {
            evictExpiredEntries(cutoff);
        }
    }

    public void recordInvalidRequest(UUID userId, Action action) {
        if (userId == null) {
            return;
        }
        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW);
        String key = action.name() + ":" + userId;
        Deque<Instant> timestamps = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
                timestamps.pollFirst();
            }
            timestamps.addLast(now);
        }
    }

    void evictExpiredEntries(Instant cutoff) {
        buckets.forEach((key, deque) -> {
            synchronized (deque) {
                while (!deque.isEmpty() && !deque.peekFirst().isAfter(cutoff)) {
                    deque.pollFirst();
                }
                if (deque.isEmpty()) {
                    buckets.remove(key, deque);
                }
            }
        });
    }

    int activeBucketCount() {
        return buckets.size();
    }
}
