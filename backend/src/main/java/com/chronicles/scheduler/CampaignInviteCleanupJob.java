package com.chronicles.scheduler;

import com.chronicles.domain.CampaignInviteStatus;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.InviteAttemptRepository;
import com.chronicles.repository.JoinAttemptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Limpeza física diária (FR-INV-05, D-20). As listagens já escondem convites expirados antes deste job:
 * ele só impede o crescimento sem fim das tabelas de convites e de contadores.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CampaignInviteCleanupJob {

    public static final Duration INVITE_RETENTION = Duration.ofHours(24);
    public static final Duration JOIN_ATTEMPT_RETENTION = Duration.ofHours(24);
    public static final Duration INVITE_ATTEMPT_RETENTION = Duration.ofHours(1);

    private final CampaignInviteRepository campaignInviteRepository;
    private final JoinAttemptRepository joinAttemptRepository;
    private final InviteAttemptRepository inviteAttemptRepository;
    private final Clock clock;

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void cleanup() {
        Instant now = clock.instant();

        // ACCEPTED é o registro de quem entrou por convite: não é apagado
        long invites = campaignInviteRepository.deleteByStatusNotAndCreatedAtBefore(
                CampaignInviteStatus.ACCEPTED, now.minus(INVITE_RETENTION));
        long joinAttempts = joinAttemptRepository.deleteByLastAttemptAtBefore(now.minus(JOIN_ATTEMPT_RETENTION));
        long inviteAttempts = inviteAttemptRepository.deleteByCreatedAtBefore(now.minus(INVITE_ATTEMPT_RETENTION));

        log.info("Limpeza de convites concluída: {} convites, {} contadores de join e {} tentativas de convite removidos",
                invites, joinAttempts, inviteAttempts);
    }
}
