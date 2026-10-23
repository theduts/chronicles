package com.chronicles.service;

import com.chronicles.domain.JoinAttempt;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.repository.JoinAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Bloqueio crescente do POST /api/campaigns/join por código inválido (D-17, FR-INV-12).
 * A chave é sempre o id do usuário logado, nunca o IP (D-18). Nenhum método lança ao gravar:
 * quem orquestra decide quando responder 429, para o bloqueio ser comitado em transação própria.
 */
@Service
@RequiredArgsConstructor
public class JoinRateLimitService {

    public static final int TIER_1_ATTEMPTS = 3;
    public static final Duration TIER_1_DURATION = Duration.ofMinutes(1);

    public static final int TIER_2_ATTEMPTS = 5;
    public static final Duration TIER_2_DURATION = Duration.ofMinutes(5);

    public static final int TIER_3_ATTEMPTS = 10;
    public static final Duration TIER_3_DURATION = Duration.ofMinutes(30);

    public static final Duration RESET_AFTER = Duration.ofHours(24);

    public static final String BLOCK_DETAIL = "Muitas tentativas com código inválido. Aguarde para tentar de novo.";

    private final JoinAttemptRepository joinAttemptRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public void checkNotBlocked(UUID userId) {
        joinAttemptRepository.findById(userId).ifPresent(attempt -> {
            Instant blockedUntil = attempt.getBlockedUntil();
            Instant now = clock.instant();
            if (blockedUntil != null && blockedUntil.isAfter(now)) {
                long remaining = Math.max(1L,
                        (long) Math.ceil((blockedUntil.toEpochMilli() - now.toEpochMilli()) / 1000.0));
                throw new RateLimitedActionException(BLOCK_DETAIL, remaining);
            }
        });
    }

    /** Registra uma falha e devolve os segundos de bloqueio aplicados, vazio quando não houve bloqueio. */
    @Transactional
    public OptionalLong recordFailure(UUID userId) {
        Instant now = clock.instant();

        // Trava a linha para o read-modify-write: falhas simultâneas do mesmo usuário são serializadas e
        // nenhuma contagem se perde. Se a linha não existe (primeira falha, ou um join bem-sucedido a apagou,
        // D-17), cria e trava de novo; a trava vem antes do delete do recordSuccess, que então espera (WR-02).
        JoinAttempt attempt = joinAttemptRepository.findByIdForUpdate(userId).orElseGet(() -> {
            joinAttemptRepository.insertIfAbsent(userId, now);
            return joinAttemptRepository.findByIdForUpdate(userId)
                    .orElseThrow(() -> new IllegalStateException("Contador de tentativas do /join não encontrado"));
        });

        // D-19: mais de 24h desde a última falha zera o contador (exatamente 24h continua contando)
        if (attempt.getLastAttemptAt().isBefore(now.minus(RESET_AFTER))) {
            attempt.setAttemptCount(0);
            attempt.setFirstAttemptAt(now);
            attempt.setBlockedUntil(null);
        }

        int newCount = attempt.getAttemptCount() + 1;
        attempt.setAttemptCount(newCount);
        attempt.setLastAttemptAt(now);

        Instant blockUntil = computeBlockUntil(newCount, now);
        attempt.setBlockedUntil(blockUntil);
        joinAttemptRepository.save(attempt);

        if (blockUntil == null) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(Math.max(1L, Duration.between(now, blockUntil).toSeconds()));
    }

    @Transactional
    public void recordSuccess(UUID userId) {
        joinAttemptRepository.findById(userId).ifPresent(joinAttemptRepository::delete);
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
