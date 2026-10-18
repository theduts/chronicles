package com.chronicles.scheduler;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignInvite;
import com.chronicles.domain.CampaignInviteStatus;
import com.chronicles.domain.InviteAttempt;
import com.chronicles.domain.JoinAttempt;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.InviteAttemptRepository;
import com.chronicles.repository.JoinAttemptRepository;
import com.chronicles.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@SpringBootTest
@Transactional
class CampaignInviteCleanupJobTest {

    @Autowired
    private CampaignInviteCleanupJob job;

    @Autowired
    private CampaignInviteRepository campaignInviteRepository;

    @Autowired
    private JoinAttemptRepository joinAttemptRepository;

    @Autowired
    private InviteAttemptRepository inviteAttemptRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("cleanup passes the 24h, 24h and 1h cutoffs and keeps ACCEPTED invites out of the delete")
    void shouldPassCorrectCutoffsToRepositories() {
        CampaignInviteRepository invites = mock(CampaignInviteRepository.class);
        JoinAttemptRepository joins = mock(JoinAttemptRepository.class);
        InviteAttemptRepository attempts = mock(InviteAttemptRepository.class);
        Instant now = Instant.parse("2026-10-15T12:00:00Z");
        CampaignInviteCleanupJob unit = new CampaignInviteCleanupJob(invites, joins, attempts, Clock.fixed(now, ZoneOffset.UTC));

        unit.cleanup();

        ArgumentCaptor<CampaignInviteStatus> status = ArgumentCaptor.forClass(CampaignInviteStatus.class);
        ArgumentCaptor<Instant> inviteCutoff = ArgumentCaptor.forClass(Instant.class);
        verify(invites).deleteByStatusNotAndCreatedAtBefore(status.capture(), inviteCutoff.capture());
        assertThat(status.getValue()).isEqualTo(CampaignInviteStatus.ACCEPTED);
        assertThat(inviteCutoff.getValue()).isEqualTo(now.minus(Duration.ofHours(24)));

        ArgumentCaptor<Instant> joinCutoff = ArgumentCaptor.forClass(Instant.class);
        verify(joins).deleteByLastAttemptAtBefore(joinCutoff.capture());
        assertThat(joinCutoff.getValue()).isEqualTo(now.minus(Duration.ofHours(24)));

        ArgumentCaptor<Instant> attemptCutoff = ArgumentCaptor.forClass(Instant.class);
        verify(attempts).deleteByCreatedAtBefore(attemptCutoff.capture());
        assertThat(attemptCutoff.getValue()).isEqualTo(now.minus(Duration.ofHours(1)));
    }

    private User newUser(String prefix) {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.builder()
                .username(prefix + "_" + unique)
                .email(prefix + "_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
    }

    private CampaignInvite newInvite(Campaign campaign, User dm, CampaignInviteStatus status, Duration age) {
        return campaignInviteRepository.save(CampaignInvite.builder()
                .campaign(campaign)
                .invitee(newUser("invitee"))
                .invitedBy(dm)
                .status(status)
                .createdAt(Instant.now().minus(age))
                .build());
    }

    @Test
    @DisplayName("cleanup deletes expired non-accepted invites and stale counters, keeps accepted and fresh rows, and is idempotent")
    void shouldDeleteOnlyExpiredRowsAndBeIdempotent() {
        User dm = newUser("cleandm");
        Campaign campaign = campaignRepository.save(Campaign.builder()
                .dm(dm)
                .name("Mesa da Limpeza")
                .inviteCode(UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase())
                .build());

        Duration old = Duration.ofHours(25);
        CampaignInvite oldPending = newInvite(campaign, dm, CampaignInviteStatus.PENDING, old);
        CampaignInvite oldDeclined = newInvite(campaign, dm, CampaignInviteStatus.DECLINED, old);
        CampaignInvite oldCancelled = newInvite(campaign, dm, CampaignInviteStatus.CANCELLED, old);
        CampaignInvite oldAccepted = newInvite(campaign, dm, CampaignInviteStatus.ACCEPTED, old);
        CampaignInvite freshPending = newInvite(campaign, dm, CampaignInviteStatus.PENDING, Duration.ofHours(1));

        Instant now = Instant.now();
        UUID staleUser = UUID.randomUUID();
        UUID freshUser = UUID.randomUUID();
        joinAttemptRepository.save(JoinAttempt.builder().userId(staleUser).attemptCount(2)
                .firstAttemptAt(now.minus(Duration.ofHours(25))).lastAttemptAt(now.minus(Duration.ofHours(25))).build());
        joinAttemptRepository.save(JoinAttempt.builder().userId(freshUser).attemptCount(1)
                .firstAttemptAt(now.minus(Duration.ofHours(1))).lastAttemptAt(now.minus(Duration.ofHours(1))).build());

        UUID attemptsUser = UUID.randomUUID();
        InviteAttempt staleAttempt = inviteAttemptRepository.save(InviteAttempt.builder()
                .userId(attemptsUser).createdAt(now.minus(Duration.ofMinutes(61))).build());
        InviteAttempt freshAttempt = inviteAttemptRepository.save(InviteAttempt.builder()
                .userId(attemptsUser).createdAt(now.minus(Duration.ofMinutes(30))).build());

        entityManager.flush();
        entityManager.clear();

        job.cleanup();
        entityManager.flush();
        entityManager.clear();

        assertThat(campaignInviteRepository.findById(oldPending.getId())).isEmpty();
        assertThat(campaignInviteRepository.findById(oldDeclined.getId())).isEmpty();
        assertThat(campaignInviteRepository.findById(oldCancelled.getId())).isEmpty();
        assertThat(campaignInviteRepository.findById(oldAccepted.getId())).isPresent();
        assertThat(campaignInviteRepository.findById(freshPending.getId())).isPresent();
        assertThat(joinAttemptRepository.findById(staleUser)).isEmpty();
        assertThat(joinAttemptRepository.findById(freshUser)).isPresent();
        assertThat(inviteAttemptRepository.findById(staleAttempt.getId())).isEmpty();
        assertThat(inviteAttemptRepository.findById(freshAttempt.getId())).isPresent();

        long invitesBefore = campaignInviteRepository.count();
        long joinsBefore = joinAttemptRepository.count();
        long attemptsBefore = inviteAttemptRepository.count();

        job.cleanup();
        entityManager.flush();
        entityManager.clear();

        assertThat(campaignInviteRepository.count()).isEqualTo(invitesBefore);
        assertThat(joinAttemptRepository.count()).isEqualTo(joinsBefore);
        assertThat(inviteAttemptRepository.count()).isEqualTo(attemptsBefore);
    }
}
