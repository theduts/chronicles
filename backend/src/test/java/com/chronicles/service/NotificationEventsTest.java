package com.chronicles.service;

import com.chronicles.domain.*;
import com.chronicles.domain.Character;
import com.chronicles.domain.jsonb.AttributeRow;
import com.chronicles.domain.jsonb.CharacterAttributes;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.campaign.CampaignRequest;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.dto.review.ReviewDecisionRequest;
import com.chronicles.repository.*;
import com.chronicles.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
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
class NotificationEventsTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CampaignRepository campaignRepository;
    @Autowired private CampaignPlayerRepository campaignPlayerRepository;
    @Autowired private CharacterRepository characterRepository;
    @Autowired private CharacterReviewTicketRepository ticketRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private JwtService jwtService;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockBean private FileStorageService fileStorageService;

    private User dmUser;
    private String dmToken;

    private User playerUser;
    private String playerToken;

    private User adminUser;
    private String adminToken;

    private Campaign campaign;

    @BeforeEach
    void setUp() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 8);

        dmUser = userRepository.save(User.builder()
                .username("dm_" + unique).email("dm_" + unique + "@chronicles.com")
                .passwordHash("hashed").role(Role.ROLE_USER).isActive(true).build());
        dmToken = "Bearer " + jwtService.generateToken(dmUser);

        playerUser = userRepository.save(User.builder()
                .username("player_" + unique).email("player_" + unique + "@chronicles.com")
                .passwordHash("hashed").role(Role.ROLE_USER).isActive(true).build());
        playerToken = "Bearer " + jwtService.generateToken(playerUser);

        adminUser = userRepository.save(User.builder()
                .username("admin_" + unique).email("admin_" + unique + "@chronicles.com")
                .passwordHash("hashed").role(Role.ROLE_ADMIN).isActive(true).build());
        adminToken = "Bearer " + jwtService.generateToken(adminUser);

        CampaignRequest req = CampaignRequest.builder().name("Campanha Eventos " + unique).subtitulo("Sub").universo("Tormenta").build();
        MvcResult res = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID campaignId = UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
        campaign = campaignRepository.findById(campaignId).orElseThrow();

        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(campaign.getId(), playerUser.getId()))
                .campaign(campaign)
                .user(playerUser)
                .build());
    }

    private Character createPlayerCharacter() {
        return characterRepository.save(Character.builder()
                .name("Guerreiro Valente")
                .user(playerUser)
                .campaignId(campaign.getId())
                .currentLevel(1)
                .xp(0)
                .sheet(CharacterSheet.builder().level(1).xp(0).build())
                .build());
    }

    private String insertConfirmedPersonalAsset(UUID ownerId) {
        String key = UUID.randomUUID() + ".png";
        jdbcTemplate.update(
                "INSERT INTO media_assets (id, storage_key, content_type, size_bytes, width, height, owner_id, campaign_id, status, created_at, confirmed_at) " +
                        "VALUES (?, ?, 'image/png', 50000, 100, 100, ?, NULL, 'CONFIRMED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), key, ownerId
        );
        return key;
    }

    private CharacterRequest submitRequest(int level) {
        return CharacterRequest.builder()
                .name("Guerreiro Valente")
                .campaignId(campaign.getId())
                .level(level)
                .attributes(CharacterAttributes.builder()
                        .forAttr(AttributeRow.builder().natural(18).build())
                        .build())
                .build();
    }

    @Test
    @DisplayName("Jogador pede análise: Mestre recebe REVIEW_REQUESTED acionável com refId do ticket")
    void submitReviewNotifiesDm() throws Exception {
        Character character = createPlayerCharacter();

        mockMvc.perform(post("/api/characters/{id}/submit-review", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitRequest(2))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        List<CharacterReviewTicket> tickets = ticketRepository.findByCharacterIdAndStatus(character.getId(), ReviewTicketStatus.PENDING);
        assertThat(tickets).hasSize(1);
        UUID ticketId = tickets.get(0).getId();

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].type").value("REVIEW_REQUESTED"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].actionable").value(true))
                .andExpect(jsonPath("$.items[0].refId").value(ticketId.toString()))
                .andExpect(jsonPath("$.items[0].actorName").value(playerUser.getDisplayName()));

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1))
                .andExpect(jsonPath("$.unreadInfoCount").value(0));
    }

    @Test
    @DisplayName("Reenviar pedido enquanto pendente não duplica REVIEW_REQUESTED nem altera data")
    void resubmitReviewWhilePendingDoesNotDuplicateNotification() throws Exception {
        Character character = createPlayerCharacter();

        mockMvc.perform(post("/api/characters/{id}/submit-review", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitRequest(2))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        List<Notification> notifsBefore = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(dmUser.getId()) && n.getType() == NotificationType.REVIEW_REQUESTED)
                .toList();
        assertThat(notifsBefore).hasSize(1);
        Instant createdAtBefore = notifsBefore.get(0).getCreatedAt();

        mockMvc.perform(post("/api/characters/{id}/submit-review", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitRequest(3))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        List<Notification> notifsAfter = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(dmUser.getId()) && n.getType() == NotificationType.REVIEW_REQUESTED)
                .toList();
        assertThat(notifsAfter).hasSize(1);
        assertThat(notifsAfter.get(0).getCreatedAt()).isEqualTo(createdAtBefore);
    }

    @Test
    @DisplayName("Mestre aprova ficha: pedido do Mestre fica lido e jogador recebe REVIEW_APPROVED com refId do personagem")
    void approveCharacterMarksRequestReadAndNotifiesPlayer() throws Exception {
        Character character = createPlayerCharacter();

        mockMvc.perform(post("/api/characters/{id}/submit-review", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitRequest(2))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(post("/api/campaigns/{id}/approve-character/{characterId}", campaign.getId(), character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReviewDecisionRequest("Muito bom!"))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        // Mestre: REVIEW_REQUESTED está read = true, unreadCount = 0
        Notification dmNotif = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(dmUser.getId()) && n.getType() == NotificationType.REVIEW_REQUESTED)
                .findFirst().orElseThrow();
        assertThat(dmNotif.isRead()).isTrue();
        assertThat(dmNotif.getReadAt()).isNotNull();

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        // Jogador: recebe REVIEW_APPROVED não lido
        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].type").value("REVIEW_APPROVED"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].actionable").value(false))
                .andExpect(jsonPath("$.items[0].refId").value(character.getId().toString()))
                .andExpect(jsonPath("$.items[0].actorName").value(dmUser.getDisplayName()));
    }

    @Test
    @DisplayName("Mestre recusa ficha: pedido do Mestre fica lido e jogador recebe REVIEW_REJECTED com refId do personagem")
    void rejectCharacterMarksRequestReadAndNotifiesPlayer() throws Exception {
        Character character = createPlayerCharacter();

        mockMvc.perform(post("/api/characters/{id}/submit-review", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitRequest(2))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(post("/api/campaigns/{id}/reject-character/{characterId}", campaign.getId(), character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReviewDecisionRequest("Ajuste os atributos"))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        Notification dmNotif = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(dmUser.getId()) && n.getType() == NotificationType.REVIEW_REQUESTED)
                .findFirst().orElseThrow();
        assertThat(dmNotif.isRead()).isTrue();

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].type").value("REVIEW_REJECTED"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].refId").value(character.getId().toString()));
    }

    @Test
    @DisplayName("Jogador com pedido pendente sai da campanha: Mestre recebe PLAYER_LEFT, pedido fica lido e ninguém recebe REVIEW_REJECTED")
    void playerLeavesCampaignNotifiesDmWithPlayerLeftAndMarksRequestReadWithoutReviewRejected() throws Exception {
        Character character = createPlayerCharacter();

        mockMvc.perform(post("/api/characters/{id}/submit-review", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitRequest(2))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(delete("/api/campaigns/{id}/players/me", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        // Mestre recebe PLAYER_LEFT
        List<Notification> dmLeftNotifs = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(dmUser.getId()) && n.getType() == NotificationType.PLAYER_LEFT)
                .toList();
        assertThat(dmLeftNotifs).hasSize(1);
        assertThat(dmLeftNotifs.get(0).getActorUserId()).isEqualTo(playerUser.getId());

        // Pedido de revisão do Mestre fica lido
        Notification dmReviewReq = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(dmUser.getId()) && n.getType() == NotificationType.REVIEW_REQUESTED)
                .findFirst().orElseThrow();
        assertThat(dmReviewReq.isRead()).isTrue();

        // Ninguém recebe REVIEW_REJECTED (D-14)
        List<Notification> rejectedNotifs = notificationRepository.findAll().stream()
                .filter(n -> campaign.getId().equals(n.getCampaignId())
                        && n.getType() == NotificationType.REVIEW_REJECTED)
                .toList();
        assertThat(rejectedNotifs).isEmpty();
    }

    @Test
    @DisplayName("Mestre remove jogador: jogador removido recebe PLAYER_REMOVED com actor = Mestre; admin removendo grava actor = admin")
    void dmAndAdminRemovePlayerNotifiesRemovedPlayer() throws Exception {
        // DM remove player
        mockMvc.perform(delete("/api/campaigns/{id}/players/{userId}", campaign.getId(), playerUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        List<Notification> playerNotifs = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(playerUser.getId()) && n.getType() == NotificationType.PLAYER_REMOVED)
                .toList();
        assertThat(playerNotifs).hasSize(1);
        assertThat(playerNotifs.get(0).getActorUserId()).isEqualTo(dmUser.getId());
        assertThat(playerNotifs.get(0).getCampaignId()).isEqualTo(campaign.getId());

        // Inscreve outro jogador e admin remove
        String unique = UUID.randomUUID().toString().substring(0, 8);
        User player2 = userRepository.save(User.builder()
                .username("pl2_" + unique).email("pl2_" + unique + "@chronicles.com")
                .passwordHash("hashed").role(Role.ROLE_USER).isActive(true).build());
        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(campaign.getId(), player2.getId()))
                .campaign(campaign).user(player2).build());

        mockMvc.perform(delete("/api/campaigns/{id}/players/{userId}", campaign.getId(), player2.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        List<Notification> player2Notifs = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(player2.getId()) && n.getType() == NotificationType.PLAYER_REMOVED)
                .toList();
        assertThat(player2Notifs).hasSize(1);
        assertThat(player2Notifs.get(0).getActorUserId()).isEqualTo(adminUser.getId());
    }

    @Test
    @DisplayName("Excluir campanha apaga notificações dela em cascata sem gravar novo aviso")
    void deleteCampaignCascadesNotificationsAndProducesNoNotice() throws Exception {
        Character character = createPlayerCharacter();

        mockMvc.perform(post("/api/characters/{id}/submit-review", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitRequest(2))))
                .andExpect(status().isOk());

        // Cria notificação independente para o player em outra campanha
        Campaign camp2 = campaignRepository.save(Campaign.builder().name("Camp2").dm(dmUser).inviteCode("C2_" + UUID.randomUUID().toString().substring(0, 8)).build());
        notificationRepository.save(Notification.builder()
                .recipientUserId(playerUser.getId())
                .campaignId(camp2.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(false)
                .createdAt(Instant.now())
                .build());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(delete("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        // Notificações da campanha excluída sumiram
        List<Notification> camp1Notifs = notificationRepository.findAll().stream()
                .filter(n -> campaign.getId().equals(n.getCampaignId()))
                .toList();
        assertThat(camp1Notifs).isEmpty();

        // Notificação da camp2 ainda existe
        List<Notification> camp2Notifs = notificationRepository.findAll().stream()
                .filter(n -> camp2.getId().equals(n.getCampaignId()))
                .toList();
        assertThat(camp2Notifs).hasSize(1);
    }

    @Test
    @DisplayName("Remoção de retrato: Mestre ou admin removendo gera PORTRAIT_REMOVED; dono removendo ou sem retrato não gera aviso")
    void portraitRemovalByDmOrAdminNotifiesOwner() throws Exception {
        String key = insertConfirmedPersonalAsset(playerUser.getId());
        Character character = createPlayerCharacter();
        character.setPortraitUrl(key);
        characterRepository.save(character);

        entityManager.flush();
        entityManager.clear();

        // 1. Mestre remove retrato -> jogador recebe PORTRAIT_REMOVED
        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        List<Notification> playerNotifs = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(playerUser.getId()) && n.getType() == NotificationType.PORTRAIT_REMOVED)
                .toList();
        assertThat(playerNotifs).hasSize(1);
        assertThat(playerNotifs.get(0).getActorUserId()).isEqualTo(dmUser.getId());
        assertThat(playerNotifs.get(0).getRefId()).isEqualTo(character.getId());

        // 2. Chamar delete quando não há retrato -> no-op, sem notificação nova
        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        List<Notification> playerNotifsAfter = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(playerUser.getId()) && n.getType() == NotificationType.PORTRAIT_REMOVED)
                .toList();
        assertThat(playerNotifsAfter).hasSize(1);

        // 3. Dono remove o próprio retrato -> sem notificação
        String key2 = insertConfirmedPersonalAsset(playerUser.getId());
        character.setPortraitUrl(key2);
        characterRepository.save(character);
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        List<Notification> playerNotifsSelf = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(playerUser.getId()) && n.getType() == NotificationType.PORTRAIT_REMOVED)
                .toList();
        assertThat(playerNotifsSelf).hasSize(1); // não aumentou

        // 4. Admin remove retrato alheio -> actor = admin
        String key3 = insertConfirmedPersonalAsset(playerUser.getId());
        character.setPortraitUrl(key3);
        characterRepository.save(character);
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        List<Notification> playerNotifsAdmin = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(playerUser.getId()) && n.getType() == NotificationType.PORTRAIT_REMOVED && n.getActorUserId().equals(adminUser.getId()))
                .toList();
        assertThat(playerNotifsAdmin).hasSize(1);
    }

    @Test
    @DisplayName("Evolução de nível pelo Mestre com pedido pendente marca pedido como lido sem avisar o jogador")
    void levelUpByDmWithPendingRequestMarksRequestReadWithoutPlayerNotice() throws Exception {
        Character character = createPlayerCharacter();

        mockMvc.perform(post("/api/characters/{id}/submit-review", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitRequest(2))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        // Mestre sobe nível direto
        mockMvc.perform(post("/api/campaigns/{id}/characters/{characterId}/level-up", campaign.getId(), character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitRequest(2))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        // Pedido do Mestre fica lido
        Notification dmReq = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(dmUser.getId()) && n.getType() == NotificationType.REVIEW_REQUESTED)
                .findFirst().orElseThrow();
        assertThat(dmReq.isRead()).isTrue();

        // Jogador não recebe REVIEW_APPROVED (OQ1)
        List<Notification> playerApproved = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(playerUser.getId()) && n.getType() == NotificationType.REVIEW_APPROVED)
                .toList();
        assertThat(playerApproved).isEmpty();
    }

    @Test
    @DisplayName("Aprovação legado sem ticket cadastrado ainda envia REVIEW_APPROVED para o dono")
    void legacyApprovalWithoutTicketNotifiesPlayerWithReviewApproved() throws Exception {
        Character character = createPlayerCharacter();
        character.setIsPendingReview(true);
        character.setProposedSheet(CharacterSheet.builder().level(2).build());
        characterRepository.save(character);

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(post("/api/campaigns/{id}/approve-character/{characterId}", campaign.getId(), character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        List<Notification> playerApproved = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(playerUser.getId()) && n.getType() == NotificationType.REVIEW_APPROVED)
                .toList();
        assertThat(playerApproved).hasSize(1);
    }

    @Test
    @DisplayName("Admin Mestre que aprova a própria ficha não recebe auto-notificação")
    void adminDmApprovingOwnCharacterCreatesNoSelfNotification() throws Exception {
        Campaign adminCamp = campaignRepository.save(Campaign.builder().name("Admin Camp").dm(adminUser).inviteCode("AC_" + UUID.randomUUID().toString().substring(0, 8)).build());
        Character adminChar = characterRepository.save(Character.builder()
                .name("Admin Hero")
                .user(adminUser)
                .campaignId(adminCamp.getId())
                .currentLevel(1)
                .xp(0)
                .sheet(CharacterSheet.builder().level(1).xp(0).build())
                .proposedSheet(CharacterSheet.builder().level(2).build())
                .isPendingReview(true)
                .build());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(post("/api/campaigns/{id}/approve-character/{characterId}", adminCamp.getId(), adminChar.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        List<Notification> adminNotifs = notificationRepository.findAll().stream()
                .filter(n -> n.getRecipientUserId().equals(adminUser.getId()) && n.getType() == NotificationType.REVIEW_APPROVED)
                .toList();
        assertThat(adminNotifs).isEmpty();
    }

    @Test
    @DisplayName("Dono exclui personagem com pedido pendente: aviso some da contagem e da lista do Mestre")
    void deleteCharacterWithPendingRequestRemovesGhostBadge() throws Exception {
        Character character = createPlayerCharacter();

        mockMvc.perform(post("/api/characters/{id}/submit-review", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitRequest(2))))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        // Dono exclui personagem
        mockMvc.perform(delete("/api/characters/{id}", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
    }
}
