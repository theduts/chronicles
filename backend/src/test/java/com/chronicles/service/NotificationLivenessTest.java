package com.chronicles.service;

import com.chronicles.domain.*;
import com.chronicles.dto.campaign.AddPlayerRequest;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.NotificationRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.scheduler.CampaignInviteCleanupJob;
import com.chronicles.security.JwtService;
import com.chronicles.support.MutableClock;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class NotificationLivenessTest {

    private static final Instant START = Instant.parse("2026-10-18T12:00:00Z");

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        com.chronicles.support.MutableClock testClock() {
            return new com.chronicles.support.MutableClock(START, ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private CampaignInviteRepository campaignInviteRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private CampaignInviteCleanupJob campaignInviteCleanupJob;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private com.chronicles.support.MutableClock clock;

    @Autowired
    private EntityManager entityManager;

    private User dmUser;
    private String dmToken;

    private User inviteeUser;
    private String inviteeToken;

    private Campaign campaign;

    @BeforeEach
    void setUp() throws Exception {
        clock.setInstant(START);

        String unique = UUID.randomUUID().toString().substring(0, 8);
        dmUser = userRepository.save(User.builder()
                .username("dm_" + unique)
                .email("dm_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        dmToken = "Bearer " + jwtService.generateToken(dmUser);

        inviteeUser = userRepository.save(User.builder()
                .username("player_" + unique)
                .email("player_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        inviteeToken = "Bearer " + jwtService.generateToken(inviteeUser);

        String campaignName = "Campanha Liveness " + unique;
        MvcResult createResult = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + campaignName + "\",\"subtitulo\":\"Ato I\",\"universo\":\"Tormenta\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID campaignId = UUID.fromString(objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText());
        campaign = campaignRepository.findById(campaignId).orElseThrow();
    }

    @Test
    @DisplayName("Convite com mais de 24h some da lista e da contagem mesmo com linha ainda existente no banco")
    void expiredInviteDisappearsFromListAndUnreadCount() throws Exception {
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        // No tempo T: 1 notificação não lida
        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        // Avança 24h + 1min
        clock.advance(Duration.ofHours(24).plusMinutes(1));

        // Convite ainda existe no banco
        assertThat(campaignInviteRepository.findFirstByCampaignIdAndInviteeIdAndStatus(campaign.getId(), inviteeUser.getId(), CampaignInviteStatus.PENDING)).isPresent();

        // Mas lista e contagem agora excluem o convite expirado (sem badge fantasma)
        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
    }

    @Test
    @DisplayName("Convite expurgado pelo CampaignInviteCleanupJob continua fora da lista e da contagem")
    void purgedInviteRemainsInvisible() throws Exception {
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        // Avança 25h e roda o job de limpeza das 3h
        clock.advance(Duration.ofHours(25));
        campaignInviteCleanupJob.cleanup();

        entityManager.flush();
        entityManager.clear();

        assertThat(campaignInviteRepository.findFirstByCampaignIdAndInviteeIdAndStatus(campaign.getId(), inviteeUser.getId(), CampaignInviteStatus.PENDING)).isEmpty();

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
    }

    @Test
    @DisplayName("Cenário misto: unreadCount igual ao total de não lidas visíveis e unreadInfoCount igual aos informativos")
    void mixedFixtureConsistency() throws Exception {
        // 1. Convite expirado para inviteeUser
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        clock.advance(Duration.ofHours(25));

        // 2. Novo convite VIVO (criado em T+25h) para campanha 2
        String camp2Name = "Campanha 2 " + UUID.randomUUID().toString().substring(0, 8);
        MvcResult c2Result = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + camp2Name + "\",\"subtitulo\":\"Ato II\",\"universo\":\"Tormenta\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID camp2Id = UUID.fromString(objectMapper.readTree(c2Result.getResponse().getContentAsString()).get("id").asText());

        mockMvc.perform(post("/api/campaigns/{id}/invites", camp2Id)
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        // 3. Notificação informativa não lida (ex: PLAYER_JOINED) para inviteeUser
        notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(dmUser.getId())
                .campaignId(camp2Id)
                .type(NotificationType.PLAYER_JOINED)
                .read(false)
                .createdAt(clock.instant())
                .build());

        // 4. Notificação lida
        notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(dmUser.getId())
                .campaignId(camp2Id)
                .type(NotificationType.INVITE_DECLINED)
                .read(true)
                .readAt(clock.instant())
                .createdAt(clock.instant().minusSeconds(100))
                .build());

        entityManager.flush();
        entityManager.clear();

        // Consulta unread-count: deve contar 1 convite vivo + 1 informativo não lido = 2 unread, 1 unreadInfo
        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2))
                .andExpect(jsonPath("$.unreadInfoCount").value(1));

        // Consulta GET /api/notifications: deve trazer 3 itens visíveis (o convite vivo não lido, o informativo não lido e o lido)
        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[?(@.read == false)]", hasSize(2)))
                .andExpect(jsonPath("$.items[?(@.read == true)]", hasSize(1)));
    }

    @Test
    @DisplayName("WR-01: Convite expirado e expurgado não ressuscita como lido ao aceitar novo convite")
    void expiredAndPurgedInviteIsNotResurrectedWhenReinvitedAndAccepted() throws Exception {
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        // Expira e expurga o convite 1 (deixando a notificação órfã com read=false)
        clock.advance(Duration.ofHours(25));
        campaignInviteCleanupJob.cleanup();
        entityManager.flush();
        entityManager.clear();

        // Mestre reconvida (convite 2)
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        UUID invite2Id = campaignInviteRepository
                .findFirstByCampaignIdAndInviteeIdAndStatus(campaign.getId(), inviteeUser.getId(), CampaignInviteStatus.PENDING)
                .orElseThrow().getId();

        mockMvc.perform(post("/api/invites/{id}/accept", invite2Id)
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        // Apenas o convite 2 deve aparecer como lido; o convite 1 expurgado não deve ressuscitar
        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].refId").value(invite2Id.toString()))
                .andExpect(jsonPath("$.items[0].read").value(true));
    }

    @Test
    @DisplayName("WR-01: Convite expirado e expurgado não ressuscita como lido ao recusar novo convite")
    void expiredAndPurgedInviteIsNotResurrectedWhenReinvitedAndDeclined() throws Exception {
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        clock.advance(Duration.ofHours(25));
        campaignInviteCleanupJob.cleanup();
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        UUID invite2Id = campaignInviteRepository
                .findFirstByCampaignIdAndInviteeIdAndStatus(campaign.getId(), inviteeUser.getId(), CampaignInviteStatus.PENDING)
                .orElseThrow().getId();

        mockMvc.perform(post("/api/invites/{id}/decline", invite2Id)
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].refId").value(invite2Id.toString()))
                .andExpect(jsonPath("$.items[0].read").value(true));
    }

    @Test
    @DisplayName("WR-01: Convite expirado não ressuscita como lido quando jogador entra depois pelo código")
    void expiredInviteIsNotResurrectedWhenJoiningByCode() throws Exception {
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        // Convite expira (ainda PENDING no banco)
        clock.advance(Duration.ofHours(25));

        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddPlayerRequest(campaign.getInviteCode()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        // Convite expirado não deve virar item lido visível
        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
    }
}
