package com.chronicles.service;

import com.chronicles.domain.*;
import com.chronicles.dto.campaign.AddPlayerRequest;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.NotificationRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
public class InviteNotificationsTest {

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
    private CampaignInviteService campaignInviteService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EntityManager entityManager;

    private User dmUser;
    private String dmToken;

    private User inviteeUser;
    private String inviteeToken;

    private Campaign campaign;

    @BeforeEach
    void setUp() throws Exception {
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

        String campaignName = "Campanha das Sombras " + unique;
        MvcResult createResult = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + campaignName + "\",\"subtitulo\":\"Ato I\",\"universo\":\"Tormenta\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID campaignId = UUID.fromString(objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText());
        campaign = campaignRepository.findById(campaignId).orElseThrow();
    }

    private UUID getPendingInviteId() {
        return campaignInviteRepository.findFirstByCampaignIdAndInviteeIdAndStatus(
                campaign.getId(), inviteeUser.getId(), CampaignInviteStatus.PENDING)
                .orElseThrow()
                .getId();
    }

    @Test
    @DisplayName("Convidado recusa convite: aviso fica lido e Mestre recebe INVITE_DECLINED com refId do convite")
    void declineInviteNotifiesDmAndMarksInviteeRead() throws Exception {
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        UUID inviteId = getPendingInviteId();

        mockMvc.perform(post("/api/invites/{id}/decline", inviteId)
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        // Convidado: INVITE_RECEIVED deve estar read = true
        List<Notification> inviteeNotifs = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(inviteeUser.getId()))
                .toList();
        assertThat(inviteeNotifs).hasSize(1);
        assertThat(inviteeNotifs.get(0).isRead()).isTrue();

        // Mestre: recebe INVITE_DECLINED não lido
        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].type").value("INVITE_DECLINED"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].actionable").value(false))
                .andExpect(jsonPath("$.items[0].actorName").value(inviteeUser.getDisplayName()))
                .andExpect(jsonPath("$.items[0].campaignName").value(campaign.getName()))
                .andExpect(jsonPath("$.items[0].refId").value(inviteId.toString()));

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1))
                .andExpect(jsonPath("$.unreadInfoCount").value(1));
    }

    @Test
    @DisplayName("Convidado aceita convite: Mestre recebe exatamente um PLAYER_JOINED com refId null")
    void acceptInviteNotifiesDmWithPlayerJoined() throws Exception {
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        UUID inviteId = getPendingInviteId();

        mockMvc.perform(post("/api/invites/{id}/accept", inviteId)
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].type").value("PLAYER_JOINED"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].actionable").value(false))
                .andExpect(jsonPath("$.items[0].actorName").value(inviteeUser.getDisplayName()))
                .andExpect(jsonPath("$.items[0].refId").doesNotExist());
    }

    @Test
    @DisplayName("Reconvidar após recusa cria novo aviso não lido mantendo o anterior lido")
    void reinviteAfterDeclineCreatesNewUnreadNotice() throws Exception {
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        UUID inviteId = getPendingInviteId();

        mockMvc.perform(post("/api/invites/{id}/decline", inviteId)
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        // Mestre reconvida
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        List<Notification> inviteeNotifs = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(inviteeUser.getId()))
                .toList();
        assertThat(inviteeNotifs).hasSize(2);
        long unread = inviteeNotifs.stream().filter(n -> !n.isRead()).count();
        long read = inviteeNotifs.stream().filter(Notification::isRead).count();
        assertThat(unread).isEqualTo(1);
        assertThat(read).isEqualTo(1);
    }

    @Test
    @DisplayName("Cancelar convite apaga a notificação INVITE_RECEIVED sem gerar nenhum aviso ao convidado")
    void cancelInviteDeletesNotification() throws Exception {
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        UUID inviteId = getPendingInviteId();

        mockMvc.perform(delete("/api/campaigns/{campaignId}/invites/{inviteId}", campaign.getId(), inviteId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        List<Notification> inviteeNotifs = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(inviteeUser.getId()))
                .toList();
        assertThat(inviteeNotifs).isEmpty();

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
    }

    @Test
    @DisplayName("Entrar pelo código com convite pendente marca aviso como lido e avisa Mestre que jogador entrou")
    void joinByCodeMarksInviteReadAndNotifiesDm() throws Exception {
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteRequest(inviteeUser.getEmail()))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        // Invitee entra pelo código da campanha (POST /api/campaigns/join)
        AddPlayerRequest joinReq = new AddPlayerRequest(campaign.getInviteCode());
        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(joinReq)))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        // O convite virou ACCEPTED e a notificação virou read = true
        List<Notification> inviteeNotifs = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(inviteeUser.getId()))
                .toList();
        assertThat(inviteeNotifs).hasSize(1);
        assertThat(inviteeNotifs.get(0).isRead()).isTrue();

        // O Mestre recebeu exatamente um PLAYER_JOINED
        List<Notification> dmNotifs = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(dmUser.getId()) && n.getType() == NotificationType.PLAYER_JOINED)
                .toList();
        assertThat(dmNotifs).hasSize(1);

        // Chamar enrollPlayer de novo para o mesmo usuário não cria outro PLAYER_JOINED
        campaignInviteService.enrollPlayer(campaign, inviteeUser);
        entityManager.flush();
        entityManager.clear();

        List<Notification> dmNotifsAfter = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(dmUser.getId()) && n.getType() == NotificationType.PLAYER_JOINED)
                .toList();
        assertThat(dmNotifsAfter).hasSize(1);
    }
}
