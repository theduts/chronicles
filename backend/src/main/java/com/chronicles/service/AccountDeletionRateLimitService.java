package com.chronicles.service;

import com.chronicles.domain.AccountDeletionAttempt;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.repository.AccountDeletionAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Bloqueio progressivo para DELETE /api/users/me contra força bruta de senha.
 * Usa transação isolada (REQUIRES_NEW) para sobreviver a qualquer rollback do chamador.
 */
@Service
@RequiredArgsConstructor
public class AccountDeletionRateLimitService {

    public static final int TIER_1_ATTEMPTS = 3;
    public static final Duration TIER_1_DURATION = Duration.ofMinutes(1);

    public static final int TIER_2_ATTEMPTS = 5;
    public static final Duration TIER_2_DURATION = Duration.ofMinutes(5);

    public static final int TIER_3_ATTEMPTS = 10;
    public static final Duration TIER_3_DURATION = Duration.ofMinutes(30);

    public static final Duration RESET_AFTER = Duration.ofHours(24);

    public static final String BLOCK_DETAIL = "Muitas tentativas incorretas de exclusão de conta. Aguarde para tentar novamente.";

    private final AccountDeletionAttemptRepository attemptRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int reserveAttempt(UUID userId) {
        Instant now = clock.instant();
        AccountDeletionAttempt attempt = lockOrCreate(userId, now);

        if (attempt.getLastAttemptAt().isBefore(now.minus(RESET_AFTER))) {
            attempt.setAttemptCount(0);
            attempt.setFirstAttemptAt(now);
            attempt.setBlockedUntil(null);
        }

        Instant blockedUntil = attempt.getBlockedUntil();
        if (blockedUntil != null && blockedUntil.isAfter(now)) {
            long remaining = Math.max(1L,
                    (long) Math.ceil((blockedUntil.toEpochMilli() - now.toEpochMilli()) / 1000.0));
            throw new RateLimitedActionException(BLOCK_DETAIL, remaining);
        }

        int newCount = attempt.getAttemptCount() + 1;
        attempt.setAttemptCount(newCount);
        attempt.setLastAttemptAt(now);
        attempt.setBlockedUntil(computeBlockUntil(newCount, now));
        attemptRepository.save(attempt);
        return newCount;
    }

    public OptionalLong blockSecondsAfterFailure(int reservedAttemptCount) {
        Instant now = clock.instant();
        Instant blockUntil = computeBlockUntil(reservedAttemptCount, now);
        if (blockUntil == null) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(Math.max(1L, Duration.between(now, blockUntil).toSeconds()));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void releaseAttempt(UUID userId) {
        attemptRepository.findByIdForUpdate(userId).ifPresent(attempt -> {
            int newCount = Math.max(0, attempt.getAttemptCount() - 1);
            if (newCount == 0) {
                attemptRepository.delete(attempt);
                return;
            }
            attempt.setAttemptCount(newCount);
            attempt.setBlockedUntil(null);
            attemptRepository.save(attempt);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSuccess(UUID userId) {
        attemptRepository.findById(userId).ifPresent(attemptRepository::delete);
    }

    private AccountDeletionAttempt lockOrCreate(UUID userId, Instant now) {
        return attemptRepository.findByIdForUpdate(userId).orElseGet(() -> {
            attemptRepository.insertIfAbsent(userId, now);
            return attemptRepository.findByIdForUpdate(userId)
                    .orElseThrow(() -> new IllegalStateException("Contador de tentativas de exclusão de conta não encontrado"));
        });
    }

    private Instant computeBlockUntil(int attemptCount, Instant now) {
        if (attemptCount >= TIER_3_ATTEMPTS) {
            return now.plus(TIER_3_DURATION);
        } else if (attemptCount >= TIER_2_ATTEMPTS) {
            return now.plus(TIER_2_DURATION);
        } else if (attemptCount >= TIER_1_ATTEMPTS) {
            return now.plus(TIER_1_DURATION);
        }
        return null;
    }
}
