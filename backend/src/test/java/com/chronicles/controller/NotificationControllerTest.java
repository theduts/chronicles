package com.chronicles.controller;

import com.chronicles.domain.*;
import com.chronicles.domain.Character;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.repository.*;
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

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
    private CharacterRepository characterRepository;

    @Autowired
    private CharacterReviewTicketRepository ticketRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EntityManager entityManager;

    private User dmUser;
    private String dmToken;

    private User inviteeUser;
    private String inviteeToken;

    private Campaign campaign;

    private User createTestUser(String prefix, Role role) {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.builder()
                .username(prefix + "_" + unique)
                .email(prefix + "_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(role)
                .isActive(true)
                .build());
    }

    @BeforeEach
    void setUp() throws Exception {
        dmUser = createTestUser("dm_display", Role.ROLE_USER);
        dmToken = "Bearer " + jwtService.generateToken(dmUser);

        inviteeUser = createTestUser("player_display", Role.ROLE_USER);
        inviteeToken = "Bearer " + jwtService.generateToken(inviteeUser);

        String campaignName = "Campanha das Sombras " + UUID.randomUUID().toString().substring(0, 6);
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
        InviteRequest request = new InviteRequest(inviteeUser.getEmail());
        mockMvc.perform(post("/api/campaigns/{id}/invites", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Convite enviado! Se o usuário existir, ele será notificado"));

        entityManager.flush();
        entityManager.clear();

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
        assertThat(listJson).doesNotContain(dmUser.getEmail());
        assertThat(listJson).doesNotContain(inviteeUser.getEmail());

        JsonNode root = objectMapper.readTree(listJson);
        String refIdStr = root.get("items").get(0).get("refId").asText();
        UUID refId = UUID.fromString(refIdStr);

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1))
                .andExpect(jsonPath("$.unreadInfoCount").value(0));

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0))
                .andExpect(jsonPath("$.unreadInfoCount").value(0));

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));

        mockMvc.perform(post("/api/invites/{inviteId}/accept", refId)
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        Notification notif = notificationRepository.findAll().stream()
                .filter(n -> inviteeUser.getId().equals(n.getRecipientUserId())
                        && campaign.getId().equals(n.getCampaignId())
                        && n.getType() == NotificationType.INVITE_RECEIVED
                        && refId.equals(n.getRefId()))
                .findFirst()
                .orElseThrow();
        assertThat(notif.isRead()).isTrue();
        assertThat(notif.getReadAt()).isNotNull();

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

        List<Notification> campaignNotifs = notificationRepository.findAll().stream()
                .filter(n -> campaign.getId().equals(n.getCampaignId()))
                .toList();
        assertThat(campaignNotifs).isEmpty();
    }

    @Test
    @DisplayName("GET /api/notifications sem autenticação é rejeitado com status 4xx")
    void notificationsWithoutAuthIsRejected() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Paginação por cursor percorre todas as 45 notificações (25 unread + 20 read) sem perder nenhuma")
    void keysetPaginationTraversesAllItemsDeterministically() throws Exception {
        User userA = createTestUser("user_a", Role.ROLE_USER);
        String tokenA = "Bearer " + jwtService.generateToken(userA);

        User userB = createTestUser("user_b", Role.ROLE_USER);

        Instant baseTime = Instant.parse("2026-10-01T12:00:00Z");

        Set<UUID> expectedUserAIds = new HashSet<>();

        // 25 unread para userA (com 2 compartilhando o mesmo timestamp)
        for (int i = 0; i < 25; i++) {
            Instant t = (i == 1) ? baseTime.plus(1, ChronoUnit.MINUTES) : baseTime.plus(i, ChronoUnit.MINUTES);
            Notification n = notificationRepository.save(Notification.builder()
                    .recipientUserId(userA.getId())
                    .actorUserId(dmUser.getId())
                    .campaignId(campaign.getId())
                    .type(NotificationType.PLAYER_JOINED)
                    .read(false)
                    .createdAt(t.truncatedTo(ChronoUnit.MICROS))
                    .build());
            expectedUserAIds.add(n.getId());
        }

        // 20 read para userA
        for (int i = 0; i < 20; i++) {
            Instant t = baseTime.minus(i + 1, ChronoUnit.MINUTES);
            Notification n = notificationRepository.save(Notification.builder()
                    .recipientUserId(userA.getId())
                    .actorUserId(dmUser.getId())
                    .campaignId(campaign.getId())
                    .type(NotificationType.PLAYER_LEFT)
                    .read(true)
                    .createdAt(t.truncatedTo(ChronoUnit.MICROS))
                    .readAt(t.plusSeconds(5).truncatedTo(ChronoUnit.MICROS))
                    .build());
            expectedUserAIds.add(n.getId());
        }

        // 5 para userB (não devem aparecer para userA)
        Set<UUID> userBIds = new HashSet<>();
        for (int i = 0; i < 5; i++) {
            Notification n = notificationRepository.save(Notification.builder()
                    .recipientUserId(userB.getId())
                    .actorUserId(dmUser.getId())
                    .campaignId(campaign.getId())
                    .type(NotificationType.PLAYER_JOINED)
                    .read(false)
                    .createdAt(baseTime.plus(i, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS))
                    .build());
            userBIds.add(n.getId());
        }

        entityManager.flush();
        entityManager.clear();

        // Página 1: size=20
        MvcResult r1 = mockMvc.perform(get("/api/notifications?size=20")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(20)))
                .andReturn();
        JsonNode page1 = objectMapper.readTree(r1.getResponse().getContentAsString());
        String nextCursor1 = page1.get("nextCursor").asText();
        assertThat(nextCursor1).isNotEmpty();

        // Página 2: size=20 com cursor1
        MvcResult r2 = mockMvc.perform(get("/api/notifications?size=20&cursor=" + nextCursor1)
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(20)))
                .andReturn();
        JsonNode page2 = objectMapper.readTree(r2.getResponse().getContentAsString());
        String nextCursor2 = page2.get("nextCursor").asText();
        assertThat(nextCursor2).isNotEmpty();

        // Página 3: size=20 com cursor2
        MvcResult r3 = mockMvc.perform(get("/api/notifications?size=20&cursor=" + nextCursor2)
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(5)))
                .andReturn();
        JsonNode page3 = objectMapper.readTree(r3.getResponse().getContentAsString());
        assertThat(page3.get("nextCursor").isNull()).isTrue();

        Set<UUID> collectedIds = new HashSet<>();
        for (JsonNode item : page1.get("items")) {
            collectedIds.add(UUID.fromString(item.get("id").asText()));
        }
        for (JsonNode item : page2.get("items")) {
            collectedIds.add(UUID.fromString(item.get("id").asText()));
        }
        for (JsonNode item : page3.get("items")) {
            collectedIds.add(UUID.fromString(item.get("id").asText()));
        }

        assertThat(collectedIds).hasSize(45);
        assertThat(collectedIds).isEqualTo(expectedUserAIds);
        for (UUID bId : userBIds) {
            assertThat(collectedIds).doesNotContain(bId);
        }
    }

    @Test
    @DisplayName("Marcar notificações como lidas entre páginas mantém a união de todas as notificações sem perdas")
    void markReadBetweenPagesKeepsAllItemsInUnion() throws Exception {
        User userA = createTestUser("user_flip", Role.ROLE_USER);
        String tokenA = "Bearer " + jwtService.generateToken(userA);

        Instant baseTime = Instant.parse("2026-10-01T12:00:00Z");
        Set<UUID> allIds = new HashSet<>();

        for (int i = 0; i < 25; i++) {
            Notification n = notificationRepository.save(Notification.builder()
                    .recipientUserId(userA.getId())
                    .actorUserId(dmUser.getId())
                    .campaignId(campaign.getId())
                    .type(NotificationType.PLAYER_JOINED)
                    .read(false)
                    .createdAt(baseTime.plus(i, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS))
                    .build());
            allIds.add(n.getId());
        }
        for (int i = 0; i < 20; i++) {
            Instant t = baseTime.minus(i + 1, ChronoUnit.MINUTES);
            Notification n = notificationRepository.save(Notification.builder()
                    .recipientUserId(userA.getId())
                    .actorUserId(dmUser.getId())
                    .campaignId(campaign.getId())
                    .type(NotificationType.PLAYER_LEFT)
                    .read(true)
                    .createdAt(t.truncatedTo(ChronoUnit.MICROS))
                    .readAt(t.plusSeconds(5).truncatedTo(ChronoUnit.MICROS))
                    .build());
            allIds.add(n.getId());
        }

        entityManager.flush();
        entityManager.clear();

        // 1. Carrega página 1
        MvcResult r1 = mockMvc.perform(get("/api/notifications?size=20")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode page1 = objectMapper.readTree(r1.getResponse().getContentAsString());
        String oldNextCursor = page1.get("nextCursor").asText();

        // 2. Marca 3 avisos informativos da página 1 como lidos
        Set<UUID> collectedIds = new HashSet<>();
        int countMarked = 0;
        for (JsonNode item : page1.get("items")) {
            UUID id = UUID.fromString(item.get("id").asText());
            collectedIds.add(id);
            if (countMarked < 3) {
                mockMvc.perform(patch("/api/notifications/{id}/read", id)
                                .header(HttpHeaders.AUTHORIZATION, tokenA))
                        .andExpect(status().isNoContent());
                countMarked++;
            }
        }

        entityManager.flush();
        entityManager.clear();

        // 3. Busca página 2 com o cursor antigo
        MvcResult r2 = mockMvc.perform(get("/api/notifications?size=20&cursor=" + oldNextCursor)
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode page2 = objectMapper.readTree(r2.getResponse().getContentAsString());
        for (JsonNode item : page2.get("items")) {
            collectedIds.add(UUID.fromString(item.get("id").asText()));
        }
        String nextCursor2 = page2.hasNonNull("nextCursor") ? page2.get("nextCursor").asText() : null;

        // 4. Busca páginas restantes até nextCursor nulo
        while (nextCursor2 != null) {
            MvcResult rNext = mockMvc.perform(get("/api/notifications?size=20&cursor=" + nextCursor2)
                            .header(HttpHeaders.AUTHORIZATION, tokenA))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode pNext = objectMapper.readTree(rNext.getResponse().getContentAsString());
            for (JsonNode item : pNext.get("items")) {
                collectedIds.add(UUID.fromString(item.get("id").asText()));
            }
            nextCursor2 = pNext.hasNonNull("nextCursor") ? pNext.get("nextCursor").asText() : null;
        }

        // União contém todos os 45 IDs (nenhum sumiu!)
        assertThat(collectedIds).containsAll(allIds);
    }

    @Test
    @DisplayName("Validações de paginação: cap de size em 50, padrão 20 e cursor inválido retorna 400 'Cursor inválido.'")
    void sizeClampAndInvalidCursorValidation() throws Exception {
        User user = createTestUser("user_clamp", Role.ROLE_USER);
        String token = "Bearer " + jwtService.generateToken(user);

        for (int i = 0; i < 60; i++) {
            notificationRepository.save(Notification.builder()
                    .recipientUserId(user.getId())
                    .actorUserId(dmUser.getId())
                    .campaignId(campaign.getId())
                    .type(NotificationType.PLAYER_JOINED)
                    .read(false)
                    .createdAt(Instant.now().minusSeconds(i * 10).truncatedTo(ChronoUnit.MICROS))
                    .build());
        }

        entityManager.flush();
        entityManager.clear();

        // size=500 deve limitar a 50
        mockMvc.perform(get("/api/notifications?size=500")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(50)));

        // size ausente deve retornar 20
        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(20)));

        // cursor inválido deve responder 400 "Cursor inválido."
        mockMvc.perform(get("/api/notifications?cursor=garbage")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Cursor inválido."));

        // WR-07: cursor com timestamp fora dos limites do PostgreSQL deve responder 400 (nunca 500)
        String outOfRangeCursor = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("false|-900000000000000000|" + UUID.randomUUID()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        mockMvc.perform(get("/api/notifications?cursor=" + outOfRangeCursor)
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Cursor inválido."));
    }

    @Test
    @DisplayName("PATCH /api/notifications/{id}/read marca informativo como lido, idempotência, 404 IDOR e 409 em acionáveis")
    void markInformationalReadAndIdempotencyAndSecurity() throws Exception {
        User otherUser = createTestUser("other_u", Role.ROLE_USER);

        Notification ownInfo = notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(dmUser.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(false)
                .createdAt(Instant.now().truncatedTo(ChronoUnit.MICROS))
                .build());

        Notification foreignInfo = notificationRepository.save(Notification.builder()
                .recipientUserId(otherUser.getId())
                .actorUserId(dmUser.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(false)
                .createdAt(Instant.now().truncatedTo(ChronoUnit.MICROS))
                .build());

        Notification ownActionable = notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(dmUser.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.INVITE_RECEIVED)
                .read(false)
                .createdAt(Instant.now().truncatedTo(ChronoUnit.MICROS))
                .build());

        entityManager.flush();
        entityManager.clear();

        // 1. PATCH em próprio informativo -> 204
        mockMvc.perform(patch("/api/notifications/{id}/read", ownInfo.getId())
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNoContent());

        Notification updated = notificationRepository.findById(ownInfo.getId()).orElseThrow();
        assertThat(updated.isRead()).isTrue();
        assertThat(updated.getReadAt()).isNotNull();
        Instant initialReadAt = updated.getReadAt();

        // 2. Repetir PATCH -> 204 e readAt inalterado
        mockMvc.perform(patch("/api/notifications/{id}/read", ownInfo.getId())
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNoContent());

        Notification secondUpdate = notificationRepository.findById(ownInfo.getId()).orElseThrow();
        assertThat(secondUpdate.getReadAt()).isEqualTo(initialReadAt);

        // 3. PATCH em id de outro usuário -> 404
        mockMvc.perform(patch("/api/notifications/{id}/read", foreignInfo.getId())
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Notificação não encontrada."));

        // 4. PATCH em id inexistente -> 404
        mockMvc.perform(patch("/api/notifications/{id}/read", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Notificação não encontrada."));

        // 5. PATCH em acionável (INVITE_RECEIVED) -> 409 Conflict
        mockMvc.perform(patch("/api/notifications/{id}/read", ownActionable.getId())
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Este aviso é resolvido pela própria ação (aceitar, recusar ou revisar)."));

        Notification stillUnread = notificationRepository.findById(ownActionable.getId()).orElseThrow();
        assertThat(stillUnread.isRead()).isFalse();
    }

    @Test
    @DisplayName("POST /api/notifications/read-all marca apenas informativas próprias como lidas")
    void markAllInformationalReadMarksOnlyOwnInformational() throws Exception {
        User otherUser = createTestUser("other_read_all", Role.ROLE_USER);

        Notification ownInfo1 = notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(dmUser.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(false)
                .createdAt(Instant.now().truncatedTo(ChronoUnit.MICROS))
                .build());

        Notification ownInfo2 = notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(dmUser.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.PLAYER_LEFT)
                .read(false)
                .createdAt(Instant.now().truncatedTo(ChronoUnit.MICROS))
                .build());

        Notification ownActionable = notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(dmUser.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.INVITE_RECEIVED)
                .read(false)
                .createdAt(Instant.now().truncatedTo(ChronoUnit.MICROS))
                .build());

        Notification otherInfo = notificationRepository.save(Notification.builder()
                .recipientUserId(otherUser.getId())
                .actorUserId(dmUser.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(false)
                .createdAt(Instant.now().truncatedTo(ChronoUnit.MICROS))
                .build());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(post("/api/notifications/read-all")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        assertThat(notificationRepository.findById(ownInfo1.getId()).orElseThrow().isRead()).isTrue();
        assertThat(notificationRepository.findById(ownInfo2.getId()).orElseThrow().isRead()).isTrue();
        assertThat(notificationRepository.findById(ownActionable.getId()).orElseThrow().isRead()).isFalse();
        assertThat(notificationRepository.findById(otherInfo.getId()).orElseThrow().isRead()).isFalse();

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadInfoCount").value(0));
    }

    @Test
    @DisplayName("Resolução de nomes no servidor: admin como ator em ação de autoridade aparece como 'Administrador' sem vazar dados")
    void adminMaskingAndServerSideNameResolution() throws Exception {
        User admin = createTestUser("admin_user", Role.ROLE_ADMIN);

        Character character = characterRepository.save(Character.builder()
                .user(inviteeUser)
                .campaignId(campaign.getId())
                .name("Kaelen o Arcano")
                .currentLevel(3)
                .sheet(com.chronicles.domain.jsonb.CharacterSheet.builder().build())
                .build());

        CharacterReviewTicket ticket = ticketRepository.save(CharacterReviewTicket.builder()
                .character(character)
                .campaignId(campaign.getId())
                .player(inviteeUser)
                .status(ReviewTicketStatus.PENDING)
                .changes(objectMapper.createObjectNode())
                .build());

        // 1. Admin estrangeiro remove jogador
        Notification notifRemoved = notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(admin.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.PLAYER_REMOVED)
                .read(false)
                .createdAt(Instant.now().truncatedTo(ChronoUnit.MICROS))
                .build());

        // 2. Admin estrangeiro remove retrato
        Notification notifPortrait = notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(admin.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.PORTRAIT_REMOVED)
                .refId(character.getId())
                .read(false)
                .createdAt(Instant.now().plusSeconds(1).truncatedTo(ChronoUnit.MICROS))
                .build());

        // 3. Admin estrangeiro aprova ficha
        Notification notifApproved = notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(admin.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.REVIEW_APPROVED)
                .refId(character.getId())
                .read(false)
                .createdAt(Instant.now().plusSeconds(2).truncatedTo(ChronoUnit.MICROS))
                .build());

        // 4. Admin estrangeiro recusa ficha
        Notification notifRejected = notificationRepository.save(Notification.builder()
                .recipientUserId(inviteeUser.getId())
                .actorUserId(admin.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.REVIEW_REJECTED)
                .refId(character.getId())
                .read(false)
                .createdAt(Instant.now().plusSeconds(3).truncatedTo(ChronoUnit.MICROS))
                .build());

        // 5. REVIEW_REQUESTED (para o DM): characterName vem do ticket
        Notification notifRequested = notificationRepository.save(Notification.builder()
                .recipientUserId(dmUser.getId())
                .actorUserId(inviteeUser.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.REVIEW_REQUESTED)
                .refId(ticket.getId())
                .read(false)
                .createdAt(Instant.now().plusSeconds(4).truncatedTo(ChronoUnit.MICROS))
                .build());

        // 6. Admin atuando como jogador (PLAYER_JOINED)
        Notification notifAdminPlayer = notificationRepository.save(Notification.builder()
                .recipientUserId(dmUser.getId())
                .actorUserId(admin.getId())
                .campaignId(campaign.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(false)
                .createdAt(Instant.now().plusSeconds(5).truncatedTo(ChronoUnit.MICROS))
                .build());

        entityManager.flush();
        entityManager.clear();

        // Consulta para o jogador (notificações 1 a 4)
        MvcResult listResult = mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andReturn();

        String body = listResult.getResponse().getContentAsString();
        // Não expõe o nome de exibição do admin nem seu e-mail nem o e-mail de outros
        assertThat(body).doesNotContain(admin.getDisplayName());
        assertThat(body).doesNotContain(admin.getEmail());
        assertThat(body).doesNotContain("inviteCode");

        JsonNode items = objectMapper.readTree(body).get("items");

        // Verifica notifRemoved
        JsonNode itemRemoved = findItem(items, notifRemoved.getId());
        assertThat(itemRemoved.get("actorIsAdmin").asBoolean()).isTrue();
        assertThat(itemRemoved.get("actorName").isNull()).isTrue();
        assertThat(itemRemoved.get("campaignName").asText()).isEqualTo(campaign.getName());

        // Verifica notifPortrait
        JsonNode itemPortrait = findItem(items, notifPortrait.getId());
        assertThat(itemPortrait.get("actorIsAdmin").asBoolean()).isTrue();
        assertThat(itemPortrait.get("actorName").isNull()).isTrue();
        assertThat(itemPortrait.get("characterName").asText()).isEqualTo("Kaelen o Arcano");

        // Verifica notifApproved
        JsonNode itemApproved = findItem(items, notifApproved.getId());
        assertThat(itemApproved.get("actorIsAdmin").asBoolean()).isTrue();
        assertThat(itemApproved.get("actorName").isNull()).isTrue();
        assertThat(itemApproved.get("characterName").asText()).isEqualTo("Kaelen o Arcano");

        // Verifica notifRejected
        JsonNode itemRejected = findItem(items, notifRejected.getId());
        assertThat(itemRejected.get("actorIsAdmin").asBoolean()).isTrue();
        assertThat(itemRejected.get("actorName").isNull()).isTrue();
        assertThat(itemRejected.get("characterName").asText()).isEqualTo("Kaelen o Arcano");

        // Consulta para o DM (notificações 5 e 6)
        MvcResult dmListResult = mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode dmItems = objectMapper.readTree(dmListResult.getResponse().getContentAsString()).get("items");

        // REVIEW_REQUESTED: characterName vem do ticket, actorName é o jogador
        JsonNode itemRequested = findItem(dmItems, notifRequested.getId());
        assertThat(itemRequested.get("characterName").asText()).isEqualTo("Kaelen o Arcano");
        assertThat(itemRequested.get("actorName").asText()).isEqualTo(inviteeUser.getDisplayName());
        assertThat(itemRequested.get("actorIsAdmin").asBoolean()).isFalse();

        // Admin atuando como jogador (PLAYER_JOINED): actorIsAdmin false, actorName preenchido
        JsonNode itemAdminPlayer = findItem(dmItems, notifAdminPlayer.getId());
        assertThat(itemAdminPlayer.get("actorIsAdmin").asBoolean()).isFalse();
        assertThat(itemAdminPlayer.get("actorName").asText()).isEqualTo(admin.getDisplayName());

        // 7. Teste de resiliência: se o personagem for excluído, characterName vem null sem dar erro 500
        ticketRepository.delete(ticket);
        characterRepository.delete(character);
        entityManager.flush();
        entityManager.clear();

        MvcResult afterDeletionResult = mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, inviteeToken))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode itemsAfterDelete = objectMapper.readTree(afterDeletionResult.getResponse().getContentAsString()).get("items");
        JsonNode itemAfterDelete = findItem(itemsAfterDelete, notifApproved.getId());
        assertThat(itemAfterDelete.get("characterName").isNull()).isTrue();
    }

    private JsonNode findItem(JsonNode items, UUID id) {
        for (JsonNode item : items) {
            if (item.get("id").asText().equals(id.toString())) {
                return item;
            }
        }
        throw new NoSuchElementException("Item não encontrado: " + id);
    }
}
