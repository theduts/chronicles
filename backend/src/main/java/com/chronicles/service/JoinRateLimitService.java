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
 * A chave é sempre o id do usuário logado, nunca o IP (D-18). A tentativa é reservada antes de o código ser
 * avaliado ({@link #reserveAttempt(UUID)}), em transação própria, e por isso sobrevive ao rollback do join.
 * Só {@code reserveAttempt} lança (429, quando já bloqueado); quem orquestra decide a resposta da falha.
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

    /**
     * Decide e reserva a tentativa num único passo, com a linha do usuário travada (WR-01): o bloqueio é
     * conferido e a tentativa já é contada antes de o código ser avaliado. Assim, requisições paralelas não
     * passam todas pela checagem com o contador ainda baixo: a partir da 3ª tentativa reservada as seguintes
     * recebem 429. Devolve o número desta tentativa (para {@link #blockSecondsAfterFailure(int)}).
     * Lança 429 sem contar quando o usuário já está bloqueado.
     */
    @Transactional
    public int reserveAttempt(UUID userId) {
        Instant now = clock.instant();

        // Trava a linha para o read-modify-write. Se ela não existe (primeira tentativa, ou um join bem-sucedido a
        // apagou, D-17), cria e trava de novo; a trava vem antes do delete do recordSuccess, que então espera (WR-02).
        JoinAttempt attempt = lockOrCreate(userId, now);

        // D-19: mais de 24h desde a última tentativa zera o contador (exatamente 24h continua contando)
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
        // Bloqueio provisório: já vale para as requisições paralelas enquanto esta é avaliada.
        attempt.setBlockedUntil(computeBlockUntil(newCount, now));
        joinAttemptRepository.save(attempt);
        return newCount;
    }

    /**
     * Segundos de bloqueio que a falha da tentativa reservada produz, vazio quando ela não bloqueia.
     * A falha (404) já foi contada em {@link #reserveAttempt(UUID)}; aqui só se calcula a resposta.
     */
    public OptionalLong blockSecondsAfterFailure(int reservedAttemptCount) {
        Instant now = clock.instant();
        Instant blockUntil = computeBlockUntil(reservedAttemptCount, now);
        if (blockUntil == null) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(Math.max(1L, Duration.between(now, blockUntil).toSeconds()));
    }

    /**
     * Devolve a tentativa reservada quando o resultado não conta como código inválido (400 e 409, D-17).
     * No momento da reserva o bloqueio anterior já tinha expirado (ou não existia), então limpar é o estado certo.
     */
    @Transactional
    public void releaseAttempt(UUID userId) {
        joinAttemptRepository.findByIdForUpdate(userId).ifPresent(attempt -> {
            int newCount = Math.max(0, attempt.getAttemptCount() - 1);
            if (newCount == 0) {
                joinAttemptRepository.delete(attempt);
                return;
            }
            attempt.setAttemptCount(newCount);
            attempt.setBlockedUntil(null);
            joinAttemptRepository.save(attempt);
        });
    }

    private JoinAttempt lockOrCreate(UUID userId, Instant now) {
        return joinAttemptRepository.findByIdForUpdate(userId).orElseGet(() -> {
            joinAttemptRepository.insertIfAbsent(userId, now);
            return joinAttemptRepository.findByIdForUpdate(userId)
                    .orElseThrow(() -> new IllegalStateException("Contador de tentativas do /join não encontrado"));
        });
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
