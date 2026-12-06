package com.chronicles.scheduler;

import com.chronicles.repository.PasswordResetTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Remove tokens de redefinição de senha já vencidos. Token consumido ou invalidado já é apagado na hora; sobram
 * só os que expiraram sem uso. Os contadores do fluxo ficam em {@code login_attempts}, limpa por
 * {@link LoginAttemptCleanupJob}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PasswordResetTokenCleanupJob {

    /** Margem após o vencimento antes de apagar, para investigar um "link expirado" reportado no mesmo dia. */
    public static final Duration RETENTION_AFTER_EXPIRY = Duration.ofDays(1);

    private final PasswordResetTokenRepository tokenRepository;
    private final Clock clock;

    @Scheduled(cron = "0 20 3 * * *")
    @Transactional
    public void cleanupExpiredTokens() {
        Instant cutoff = clock.instant().minus(RETENTION_AFTER_EXPIRY);
        int deleted = tokenRepository.deleteExpiredBefore(cutoff);
        log.info("Limpeza de tokens de redefinição de senha concluída: {} registros removidos vencidos antes de {}", deleted, cutoff);
    }
}
