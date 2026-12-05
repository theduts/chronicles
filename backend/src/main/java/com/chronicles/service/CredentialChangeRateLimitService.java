package com.chronicles.service;

import com.chronicles.domain.CredentialChangeAttempt;
import com.chronicles.domain.CredentialChangeAttemptId;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.repository.CredentialChangeAttemptRepository;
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
 * Rate limiting isolado (REQUIRES_NEW) para alterações de credenciais da conta (decisions/info_alteration.md §4.2):
 * - PASSWORD_CHECK: bloqueio progressivo (3/5/10 falhas -> 1min/5min/30min).
 * - EMAIL_CHANGE: 5 tentativas por hora por usuário (independente do resultado).
 * - USERNAME_CHANGE: 5 alterações por hora por usuário.
 */
@Service
@RequiredArgsConstructor
public class CredentialChangeRateLimitService {

    public static final int TIER_1_ATTEMPTS = 3;
    public static final Duration TIER_1_DURATION = Duration.ofMinutes(1);

    public static final int TIER_2_ATTEMPTS = 5;
    public static final Duration TIER_2_DURATION = Duration.ofMinutes(5);

    public static final int TIER_3_ATTEMPTS = 10;
    public static final Duration TIER_3_DURATION = Duration.ofMinutes(30);

    public static final Duration PASSWORD_RESET_AFTER = Duration.ofHours(24);

    public static final int HOURLY_ACTION_LIMIT = 5;
    public static final Duration HOURLY_WINDOW = Duration.ofHours(1);

    public static final String PASSWORD_BLOCK_DETAIL =
            "Muitas tentativas incorretas de senha.";
    public static final String EMAIL_CHANGE_LIMIT_DETAIL =
            "Limite de tentativas de alteração de e-mail atingido.";
    public static final String USERNAME_CHANGE_LIMIT_DETAIL =
            "Limite de alterações de nome de usuário atingido.";

    private final CredentialChangeAttemptRepository attemptRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void checkPasswordNotBlocked(UUID userId) {
        Instant now = clock.instant();
        attemptRepository.findById(new CredentialChangeAttemptId(userId, CredentialChangeAttempt.KIND_PASSWORD_CHECK))
                .ifPresent(attempt -> {
                    Instant blockedUntil = attempt.getBlockedUntil();
                    if (blockedUntil != null && blockedUntil.isAfter(now)) {
                        long remaining = ceilSeconds(now, blockedUntil);
                        throw new RateLimitedActionException(PASSWORD_BLOCK_DETAIL, remaining);
                    }
                });
    }

    /**
     * Registra uma falha de senha em transação isolada (commit garantido) e retorna os segundos de bloqueio
     * caso um patamar (3/5/10) tenha sido atingido.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OptionalLong recordPasswordFailure(UUID userId) {
        Instant now = clock.instant();
        CredentialChangeAttempt attempt = lockOrCreate(userId, CredentialChangeAttempt.KIND_PASSWORD_CHECK, now);

        Instant blockedUntil = attempt.getBlockedUntil();
        if (blockedUntil != null && blockedUntil.isAfter(now)) {
            return OptionalLong.of(ceilSeconds(now, blockedUntil));
        }

        if (attempt.getLastAttemptAt().isBefore(now.minus(PASSWORD_RESET_AFTER))) {
            attempt.setAttemptCount(0);
            attempt.setFirstAttemptAt(now);
            attempt.setBlockedUntil(null);
        }

        int newCount = attempt.getAttemptCount() + 1;
        attempt.setAttemptCount(newCount);
        attempt.setLastAttemptAt(now);
        Instant newBlock = computePasswordBlockUntil(newCount, now);
        attempt.setBlockedUntil(newBlock);
        attemptRepository.save(attempt);

        if (newBlock != null) {
            return OptionalLong.of(ceilSeconds(now, newBlock));
        }
        return OptionalLong.empty();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void clearPasswordFailures(UUID userId) {
        attemptRepository.findById(new CredentialChangeAttemptId(userId, CredentialChangeAttempt.KIND_PASSWORD_CHECK))
                .ifPresent(attemptRepository::delete);
    }

    /**
     * Aplica o limite de 5 operações/hora para EMAIL_CHANGE ou USERNAME_CHANGE.
     * Sempre grava a tentativa em REQUIRES_NEW (mesmo que o fluxo subsequente dê 409/400).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void checkAndRecordHourlyAction(UUID userId, String kind) {
        Instant now = clock.instant();
        CredentialChangeAttempt attempt = lockOrCreate(userId, kind, now);

        if (attempt.getFirstAttemptAt().isBefore(now.minus(HOURLY_WINDOW))) {
            attempt.setAttemptCount(0);
            attempt.setFirstAttemptAt(now);
            attempt.setBlockedUntil(null);
        }

        if (attempt.getAttemptCount() >= HOURLY_ACTION_LIMIT) {
            Instant windowEnd = attempt.getFirstAttemptAt().plus(HOURLY_WINDOW);
            long remaining = ceilSeconds(now, windowEnd);
            String detail = CredentialChangeAttempt.KIND_EMAIL_CHANGE.equals(kind)
                    ? EMAIL_CHANGE_LIMIT_DETAIL
                    : USERNAME_CHANGE_LIMIT_DETAIL;
            throw new RateLimitedActionException(detail, remaining);
        }

        attempt.setAttemptCount(attempt.getAttemptCount() + 1);
        attempt.setLastAttemptAt(now);
        attemptRepository.save(attempt);
    }

    private CredentialChangeAttempt lockOrCreate(UUID userId, String kind, Instant now) {
        return attemptRepository.findForUpdate(userId, kind).orElseGet(() -> {
            attemptRepository.insertIfAbsent(userId, kind, now);
            return attemptRepository.findForUpdate(userId, kind)
                    .orElseThrow(() -> new IllegalStateException("Contador de tentativas de credenciais não encontrado"));
        });
    }

    private static Instant computePasswordBlockUntil(int attemptCount, Instant now) {
        if (attemptCount >= TIER_3_ATTEMPTS) {
            return now.plus(TIER_3_DURATION);
        } else if (attemptCount >= TIER_2_ATTEMPTS) {
            return now.plus(TIER_2_DURATION);
        } else if (attemptCount >= TIER_1_ATTEMPTS) {
            return now.plus(TIER_1_DURATION);
        }
        return null;
    }

    private static long ceilSeconds(Instant now, Instant until) {
        long millis = until.toEpochMilli() - now.toEpochMilli();
        return Math.max(1L, (long) Math.ceil(millis / 1000.0));
    }
}
