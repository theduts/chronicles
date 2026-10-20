package com.chronicles.service;

import com.chronicles.domain.InviteAttempt;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.repository.InviteAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Limite de 10 convites por hora por Mestre (D-21). Toda tentativa conta, inclusive e-mail inexistente,
 * para a contagem nunca revelar quais e-mails existem. Janela deslizante e estrita: com 10 linhas
 * criadas depois de (agora - 1h), a próxima tentativa é recusada sem ser gravada.
 */
@Service
@RequiredArgsConstructor
public class InviteRateLimitService {

    public static final int MAX_INVITES_PER_HOUR = 10;
    public static final Duration WINDOW = Duration.ofHours(1);
    public static final String LIMIT_DETAIL = "Você atingiu o limite de 10 convites por hora. Tente novamente mais tarde.";

    private final InviteAttemptRepository inviteAttemptRepository;
    private final Clock clock;

    /**
     * Participa da transação do chamador (sem REQUIRES_NEW de propósito: abrir uma segunda conexão com a
     * primeira ainda presa esgota o pool sob carga). A trava por Mestre vale até o commit do chamador.
     */
    @Transactional
    public void checkAndRecord(UUID userId) {
        // Serializa por Mestre até o fim da transação: 30 convites simultâneos não leem todos "0 tentativas" (WR-03).
        inviteAttemptRepository.lockUser("invite-attempts:" + userId);

        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW);

        if (inviteAttemptRepository.countByUserIdAndCreatedAtAfter(userId, cutoff) >= MAX_INVITES_PER_HOUR) {
            long retryAfter = inviteAttemptRepository.findFirstByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(userId, cutoff)
                    .map(oldest -> secondsCeil(Duration.between(now, oldest.getCreatedAt().plus(WINDOW))))
                    .orElse(1L);
            throw new RateLimitedActionException(LIMIT_DETAIL, Math.max(1, retryAfter));
        }

        inviteAttemptRepository.save(InviteAttempt.builder()
                .userId(userId)
                .createdAt(now)
                .build());
    }

    private static long secondsCeil(Duration duration) {
        long seconds = duration.getSeconds();
        return duration.getNano() > 0 ? seconds + 1 : seconds;
    }
}
