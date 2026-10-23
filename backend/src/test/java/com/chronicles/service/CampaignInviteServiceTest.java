package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignInvite;
import com.chronicles.domain.CampaignInviteStatus;
import com.chronicles.domain.CampaignPlayer;
import com.chronicles.domain.CampaignPlayerId;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.exception.CodedResponseStatusException;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.support.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class CampaignInviteServiceTest {

    private static final Instant START = Instant.parse("2026-10-18T12:00:00Z");

    @TestConfiguration
    static class ClockConfig {
        // Nome diferente de "clock" para não sobrescrever o bean de TimeConfig; @Primary vence a injeção por tipo.
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(START, ZoneOffset.UTC);
        }
    }

    @Autowired
    private CampaignInviteService campaignInviteService;

    @Autowired
    private CampaignService campaignService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private CampaignPlayerRepository campaignPlayerRepository;

    @Autowired
    private CampaignInviteRepository campaignInviteRepository;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User dm;
    private User invitee;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        clock.setInstant(START);
        dm = newUser("dm");
        invitee = newUser("invitee");
        campaign = campaignRepository.save(Campaign.builder()
                .dm(dm)
                .name("Mesa de Teste")
                .inviteCode(UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase())
                .build());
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

    private CampaignInvite pendingCreatedAt(Instant createdAt) {
        return campaignInviteRepository.save(CampaignInvite.builder()
                .campaign(campaign)
                .invitee(invitee)
                .invitedBy(dm)
                .status(CampaignInviteStatus.PENDING)
                .createdAt(createdAt)
                .build());
    }

    private void seedPlayers(int count) {
        for (int i = 0; i < count; i++) {
            User u = newUser("seed");
            campaignPlayerRepository.save(CampaignPlayer.builder()
                    .id(new CampaignPlayerId(campaign.getId(), u.getId()))
                    .campaign(campaign)
                    .user(u)
                    .build());
        }
    }

    private void assertStillPending(UUID inviteId) {
        CampaignInvite stored = campaignInviteRepository.findById(inviteId).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(CampaignInviteStatus.PENDING);
        assertThat(stored.getRespondedAt()).isNull();
    }

    @Test
    @DisplayName("Expiry boundary: accept of an invite exactly 24h old answers 410 and leaves it PENDING; 24h minus 1s is accepted")
    void shouldTreatExactly24HoursAsExpiredOnAccept() {
        CampaignInvite exact = pendingCreatedAt(START.minus(Duration.ofHours(24)));

        assertThatThrownBy(() -> campaignInviteService.accept(exact.getId(), invitee))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.GONE));
        assertStillPending(exact.getId());
        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaign.getId(), invitee.getId())).isFalse();

        CampaignInvite almost = campaignInviteRepository.save(CampaignInvite.builder()
                .campaign(campaign)
                .invitee(newUser("almost"))
                .invitedBy(dm)
                .status(CampaignInviteStatus.PENDING)
                .createdAt(START.minus(Duration.ofHours(24)).plusSeconds(1))
                .build());
        campaignInviteService.accept(almost.getId(), almost.getInvitee());

        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaign.getId(), almost.getInvitee().getId()))
                .isTrue();
    }

    @Test
    @DisplayName("Expiry boundary: the received list excludes an invite exactly 24h old and includes one 23h59m59s old")
    void shouldExcludeExactly24HoursFromReceivedList() {
        pendingCreatedAt(START.minus(Duration.ofHours(24)));
        assertThat(campaignInviteService.getReceivedInvites(invitee)).isEmpty();

        clock.advance(Duration.ofSeconds(1));
        // agora o mesmo convite tem 24h + 1s; um convite novo com 23h59m59s entra na lista
        User other = newUser("other");
        campaignInviteRepository.save(CampaignInvite.builder()
                .campaign(campaign)
                .invitee(other)
                .invitedBy(dm)
                .status(CampaignInviteStatus.PENDING)
                .createdAt(clock.instant().minus(Duration.ofHours(23).plusMinutes(59).plusSeconds(59)))
                .build());

        assertThat(campaignInviteService.getReceivedInvites(other)).hasSize(1);
        assertThat(campaignInviteService.getReceivedInvites(invitee)).isEmpty();
    }

    @Test
    @DisplayName("Enrollment: with 9 players the accept succeeds and the campaign ends with 10")
    void shouldAcceptWithNinePlayers() {
        seedPlayers(9);
        CampaignInvite invite = pendingCreatedAt(START);

        campaignInviteService.accept(invite.getId(), invitee);

        assertThat(campaignPlayerRepository.countByCampaignId(campaign.getId())).isEqualTo(10);
        CampaignInvite stored = campaignInviteRepository.findById(invite.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(CampaignInviteStatus.ACCEPTED);
        assertThat(stored.getRespondedAt()).isNotNull();
    }

    @Test
    @DisplayName("Enrollment: with 10 players the accept answers 409 'Campanha cheia.' and the invite stays PENDING")
    void shouldRejectAcceptWhenCampaignIsFull() {
        seedPlayers(10);
        CampaignInvite invite = pendingCreatedAt(START);

        assertThatThrownBy(() -> campaignInviteService.accept(invite.getId(), invitee))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getReason()).isEqualTo("Campanha cheia.");
                    assertThat(e).isInstanceOfSatisfying(CodedResponseStatusException.class,
                            coded -> assertThat(coded.getCode()).isEqualTo(CodedResponseStatusException.CAMPAIGN_FULL));
                });

        assertStillPending(invite.getId());
        assertThat(campaignPlayerRepository.countByCampaignId(campaign.getId())).isEqualTo(10);
    }

    @Test
    @DisplayName("Enrollment: with 10 players joining by code answers 409 'Campanha cheia.'")
    void shouldRejectJoinByCodeWhenCampaignIsFull() {
        seedPlayers(10);

        assertThatThrownBy(() -> campaignService.joinByInviteCode(campaign.getInviteCode(), invitee))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getReason()).isEqualTo("Campanha cheia.");
                    assertThat(e).isInstanceOfSatisfying(CodedResponseStatusException.class,
                            coded -> assertThat(coded.getCode()).isEqualTo(CodedResponseStatusException.CAMPAIGN_FULL));
                });
        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaign.getId(), invitee.getId())).isFalse();
    }

    @Test
    @DisplayName("Enrollment: joining by code closes the user's PENDING invite as ACCEPTED and hides it from both lists")
    void shouldCloseInviteWhenJoiningByCode() {
        CampaignInvite invite = pendingCreatedAt(START);

        campaignService.joinByInviteCode(campaign.getInviteCode(), invitee);

        CampaignInvite stored = campaignInviteRepository.findById(invite.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(CampaignInviteStatus.ACCEPTED);
        assertThat(stored.getRespondedAt()).isNotNull();
        assertThat(campaignInviteService.getReceivedInvites(invitee)).isEmpty();
        assertThat(campaignInviteService.getPendingInvites(campaign.getId(), dm)).isEmpty();
    }

    @Test
    @DisplayName("Enrollment: accept after the user already joined by code answers 409 and adds no duplicate player")
    void shouldRejectAcceptAfterJoiningByCode() {
        CampaignInvite invite = pendingCreatedAt(START);
        campaignService.joinByInviteCode(campaign.getInviteCode(), invitee);

        assertThatThrownBy(() -> campaignInviteService.accept(invite.getId(), invitee))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        assertThat(campaignPlayerRepository.countByCampaignId(campaign.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("Accept revalidates the status under the campaign lock: an invite cancelled behind the cached entity answers 409 and enrolls nobody")
    void shouldNotEnrollWhenInviteWasCancelledBehindTheCachedEntity() {
        CampaignInvite invite = pendingCreatedAt(START);
        campaignInviteRepository.flush();
        // simula o cancelamento de outra transação já comitada: a instância no contexto continua PENDING
        jdbcTemplate.update("UPDATE campaign_invites SET status = 'CANCELLED' WHERE id = ?", invite.getId());

        assertThatThrownBy(() -> campaignInviteService.accept(invite.getId(), invitee))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaign.getId(), invitee.getId())).isFalse();
    }

    @Test
    @DisplayName("Decline revalidates the status under the campaign lock: an invite accepted or cancelled behind the cached entity answers 409 and keeps its final status")
    void shouldNotOverwriteFinalStatusOnDeclineBehindTheCachedEntity() {
        CampaignInvite invite = pendingCreatedAt(START);
        campaignInviteRepository.flush();
        // simula o cancelamento de outra transação já comitada: a instância no contexto continua PENDING
        jdbcTemplate.update("UPDATE campaign_invites SET status = 'CANCELLED' WHERE id = ?", invite.getId());

        assertThatThrownBy(() -> campaignInviteService.decline(invite.getId(), invitee))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        // o save do decline não pode ter rodado: o status terminal continua o que o banco tinha
        campaignInviteRepository.flush();
        String stored = jdbcTemplate.queryForObject(
                "SELECT status FROM campaign_invites WHERE id = ?", String.class, invite.getId());
        assertThat(stored).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("Join by code: a code rotated by regenerate no longer finds the campaign (404)")
    void shouldRejectJoinWithRotatedCode() {
        String oldCode = campaign.getInviteCode();
        campaignService.regenerateInviteCode(campaign.getId(), dm);

        assertThatThrownBy(() -> campaignService.joinByInviteCode(oldCode, invitee))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaign.getId(), invitee.getId())).isFalse();
    }
}
