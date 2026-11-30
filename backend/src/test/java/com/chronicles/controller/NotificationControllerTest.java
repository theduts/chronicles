package com.chronicles.controller;

import com.chronicles.domain.*;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.NotificationRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class NotificationControllerTest {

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
                .username("dm_display_" + unique)
                .email("dm_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        dmToken = "Bearer " + jwtService.generateToken(dmUser);

        inviteeUser = userRepository.save(User.builder()
                .username("player_display_" + unique)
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

    @Test
    @DisplayName("Convite para usuário cadastrado cria notificação INVITE_RECEIVED ponta a ponta sem expor e-mails")
    void inviteCreatesNotificationAndAcceptMarksItRead() throws Exception {
        // 1. Mestre envia convite para usuário cadastrado
        InviteRequest request = new InviteRequest(inviteeUser.getEmail());
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Convite enviado! Se o usuário existir, ele será notificado"));

        entityManager.flush();
        entityManager.clear();

        // 2. Invitee consulta GET /api/notifications
        MvcResult listResult = mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].type").value("INVITE_RECEIVED"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].actionable").value(true))
                .andExpect(jsonPath("$.items[0].campaignId").value(campaign.getId().toString()))
                .andExpect(jsonPath("$.items[0].campaignName").value(campaign.getName()))
                .andExpect(jsonPath("$.items[0].actorName").value(dmUser.getDisplayName()))
                .andExpect(jsonPath("$.items[0].actorIsAdmin").value(false))
                .andExpect(jsonPath("$.nextCursor").doesNotExist())
                .andReturn();

        String listJson = listResult.getResponse().getContentAsString();
        // Não deve expor o e-mail do Mestre nem do convidado
        assertThat(listJson).doesNotContain(dmUser.getEmail());
        assertThat(listJson).doesNotContain(inviteeUser.getEmail());

        JsonNode root = objectMapper.readTree(listJson);
        String refIdStr = root.get("items").get(0).get("refId").asText();
        UUID refId = UUID.fromString(refIdStr);

        // 3. Invitee consulta unread-count
        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1))
                .andExpect(jsonPath("$.unreadInfoCount").value(0));

        // 4. DM consulta unread-count e notifications (não deve ver a notificação do invitee)
        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0))
                .andExpect(jsonPath("$.unreadInfoCount").value(0));

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));

        // 5. Invitee aceita o convite via POST /api/invites/{refId}/accept
        mockMvc.perform(post("/api/invites/{inviteId}/accept", refId)
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        // 6. Notificação deve estar read = true e readAt preenchido
        List<Notification> notifications = notificationRepository.findAll();
        assertThat(notifications).hasSize(1);
        Notification notif = notifications.get(0);
        assertThat(notif.isRead()).isTrue();
        assertThat(notif.getReadAt()).isNotNull();

        // 7. unread-count para invitee agora é 0
        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0))
                .andExpect(jsonPath("$.unreadInfoCount").value(0));
    }

    @Test
    @DisplayName("Convite para e-mail inexistente retorna resposta uniforme e não cria notificação")
    void inviteUnknownEmailCreatesNoNotification() throws Exception {
        InviteRequest request = new InviteRequest("desconhecido_" + UUID.randomUUID() + "@chronicles.com");
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Convite enviado! Se o usuário existir, ele será notificado"));

        entityManager.flush();
        entityManager.clear();

        assertThat(notificationRepository.count()).isZero();
    }

    @Test
    @DisplayName("GET /api/notifications sem autenticação é rejeitado com status 4xx")
    void notificationsWithoutAuthIsRejected() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isForbidden());
    }
}
