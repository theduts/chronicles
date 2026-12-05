package com.chronicles.scheduler;

import com.chronicles.repository.CredentialChangeAttemptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class CredentialChangeAttemptCleanupJob {

    public static final Duration RETENTION_WINDOW = Duration.ofDays(7);

    private final CredentialChangeAttemptRepository attemptRepository;
    private final Clock clock;

    @Scheduled(cron = "0 10 3 * * *")
    @Transactional
    public void cleanupStaleAttempts() {
        Instant cutoff = clock.instant().minus(RETENTION_WINDOW);
        long deleted = attemptRepository.deleteByLastAttemptAtBefore(cutoff);
        log.info("Limpeza de tentativas de alteração de credenciais concluída: {} registros removidos anteriores a {}", deleted, cutoff);
    }
}
