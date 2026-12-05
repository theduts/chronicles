package com.chronicles.controller;

import com.chronicles.domain.BestiaryMonster;
import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignChronicle;
import com.chronicles.domain.CampaignInvite;
import com.chronicles.domain.CampaignInviteStatus;
import com.chronicles.domain.CampaignLore;
import com.chronicles.domain.CampaignNpc;
import com.chronicles.domain.CampaignPlayer;
import com.chronicles.domain.CampaignPlayerId;
import com.chronicles.domain.Character;
import com.chronicles.domain.CharacterReviewTicket;
import com.chronicles.domain.Contract;
import com.chronicles.domain.InviteAttempt;
import com.chronicles.domain.JoinAttempt;
import com.chronicles.domain.LoginAttempt;
import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaUploadAttempt;
import com.chronicles.domain.Note;
import com.chronicles.domain.Notification;
import com.chronicles.domain.NotificationType;
import com.chronicles.domain.ReviewTicketStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.account.DeleteAccountRequest;
import com.chronicles.dto.auth.RegisterRequest;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.ProcessedImage;
import com.chronicles.repository.AccountDeletionAttemptRepository;
import com.chronicles.repository.BestiaryMonsterRepository;
import com.chronicles.repository.CampaignChronicleRepository;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignLoreRepository;
import com.chronicles.repository.CampaignNpcRepository;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.CharacterReviewTicketRepository;
import com.chronicles.repository.ContractRepository;
import com.chronicles.repository.InviteAttemptRepository;
import com.chronicles.repository.JoinAttemptRepository;
import com.chronicles.repository.LoginAttemptRepository;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.MediaUploadAttemptRepository;
import com.chronicles.repository.NoteRepository;
import com.chronicles.repository.NotificationRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.chronicles.service.FileStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AccountDeletionControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private CampaignRepository campaignRepository;
    @Autowired private CampaignPlayerRepository campaignPlayerRepository;
    @Autowired private CharacterRepository characterRepository;
    @Autowired private CharacterReviewTicketRepository ticketRepository;
    @Autowired private CampaignChronicleRepository chronicleRepository;
    @Autowired private CampaignLoreRepository loreRepository;
    @Autowired private CampaignNpcRepository npcRepository;
    @Autowired private BestiaryMonsterRepository bestiaryRepository;
    @Autowired private ContractRepository contractRepository;
    @Autowired private NoteRepository noteRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private LoginAttemptRepository loginAttemptRepository;
    @Autowired private JoinAttemptRepository joinAttemptRepository;
    @Autowired private InviteAttemptRepository inviteAttemptRepository;
    @Autowired private MediaUploadAttemptRepository mediaUploadAttemptRepository;
    @Autowired private CampaignInviteRepository campaignInviteRepository;
    @Autowired private AccountDeletionAttemptRepository deletionAttemptRepository;
    @Autowired private MediaAssetRepository mediaAssetRepository;
    @Autowired private MediaAssetService mediaAssetService;

    @MockBean
    private FileStorageService fileStorageService;

    private final List<UUID> createdUserIds = new ArrayList<>();
    private final List<String> createdLoginIdentifiers = new ArrayList<>();
    private final List<UUID> createdFeedbackIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        reset(fileStorageService);
        for (UUID fid : createdFeedbackIds) {
            jdbcTemplate.update("DELETE FROM feedbacks WHERE id = ?", fid);
        }
        for (UUID uid : createdUserIds) {
            jdbcTemplate.update("DELETE FROM account_deletion_attempts WHERE user_id = ?", uid);
            jdbcTemplate.update("DELETE FROM join_attempts WHERE user_id = ?", uid);
            jdbcTemplate.update("DELETE FROM invite_attempts WHERE user_id = ?", uid);
            jdbcTemplate.update("DELETE FROM media_upload_attempts WHERE user_id = ?", uid);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", uid);
        }
        for (String id : createdLoginIdentifiers) {
            jdbcTemplate.update("DELETE FROM login_attempts WHERE LOWER(identifier) = ?", id.toLowerCase());
        }
        createdFeedbackIds.clear();
        createdUserIds.clear();
        createdLoginIdentifiers.clear();
    }

    private User createUser(String prefix, Role role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .username(prefix + "_" + suffix)
                .email(prefix + "_" + suffix + "@chronicles.com")
                .passwordHash(passwordEncoder.encode("Secret123!"))
                .role(role)
                .isActive(true)
                .build());
        createdUserIds.add(user.getId());
        createdLoginIdentifiers.add(user.getEmail());
        createdLoginIdentifiers.add(user.getActualUsername());
        return user;
    }

    @Test
    @DisplayName("GET /api/users/me/deletion-summary retorna contagens reais incluindo geografia/local e personas deduplicadas")
    void deletionSummary_returnsAccurateCounts() throws Exception {
        User dm = createUser("dm_sum", Role.ROLE_USER);
        User player = createUser("pl_sum", Role.ROLE_USER);

        characterRepository.save(Character.builder()
                .user(dm)
                .name("Aldric")
                .race("Humano")
                .classKit("Cavaleiro")
                .currentLevel(5)
                .sheet(new CharacterSheet())
                .build());

        Campaign campaign = campaignRepository.save(Campaign.builder()
                .dm(dm)
                .name("Reino das Cinzas")
                .inviteCode("INV" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .isActive(true)
                .build());

        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(campaign.getId(), player.getId()))
                .campaign(campaign)
                .user(player)
                .build());

        chronicleRepository.save(CampaignChronicle.builder()
                .campaign(campaign)
                .author(dm)
                .sessionNumber(1)
                .title("Sessão I")
                .narrative("Narrativa da sessão I")
                .sessionDate(LocalDate.of(2026, 12, 1))
                .build());

        loreRepository.save(CampaignLore.builder().campaign(campaign).category("galeria").title("Foto 1").data(Map.of()).build());
        loreRepository.save(CampaignLore.builder().campaign(campaign).category("deidade").title("Solis").data(Map.of()).build());
        loreRepository.save(CampaignLore.builder().campaign(campaign).category("geografia").title("Vale Sombrio").data(Map.of()).build());
        loreRepository.save(CampaignLore.builder().campaign(campaign).category("local").title("Torre Velha").data(Map.of()).build());
        loreRepository.save(CampaignLore.builder().campaign(campaign).category("mapa").title("Mapa do Norte").data(Map.of()).build());
        loreRepository.save(CampaignLore.builder().campaign(campaign).category("faccao").title("Ordem Rubra").data(Map.of()).build());

        // NPC promovido a persona + entrada espelhada na lore (deve contar como 1 persona, não 2)
        CampaignNpc npcPromoted = npcRepository.save(CampaignNpc.builder()
                .campaign(campaign)
                .name("Mestre Kael")
                .isPersona(true)
                .build());
        loreRepository.save(CampaignLore.builder()
                .campaign(campaign)
                .category("persona")
                .title("Mestre Kael")
                .data(Map.of("npcId", npcPromoted.getId().toString()))
                .build());
        // Segundo NPC com isPersona=true sem entrada na lore (deve somar +1 persona -> total 2)
        npcRepository.save(CampaignNpc.builder()
                .campaign(campaign)
                .name("Dama Lyra")
                .isPersona(true)
                .build());

        bestiaryRepository.save(BestiaryMonster.builder()
                .campaignId(campaign.getId())
                .name("Golem de Cinza")
                .category("CONSTRUCTO")
                .attributes(Map.of())
                .abilities(List.of())
                .isOfficial(false)
                .build());

        contractRepository.save(Contract.builder()
                .campaign(campaign)
                .createdBy(dm)
                .title("Caçada ao Grifo")
                .build());

        noteRepository.save(Note.builder()
                .user(dm)
                .title("Anotação secreta")
                .content("Texto")
                .build());

        String token = jwtService.generateToken(dm);

        mockMvc.perform(get("/api/users/me/deletion-summary")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(dm.getEmail()))
                .andExpect(jsonPath("$.characters.length()").value(1))
                .andExpect(jsonPath("$.characters[0].name").value("Aldric"))
                .andExpect(jsonPath("$.characters[0].level").value(5))
                .andExpect(jsonPath("$.notesCount").value(1))
                .andExpect(jsonPath("$.totalNpcsCount").value(2))
                .andExpect(jsonPath("$.totalCustomBeastsCount").value(1))
                .andExpect(jsonPath("$.campaigns.length()").value(1))
                .andExpect(jsonPath("$.campaigns[0].name").value("Reino das Cinzas"))
                .andExpect(jsonPath("$.campaigns[0].linkedPlayersCount").value(1))
                .andExpect(jsonPath("$.campaigns[0].chroniclesCount").value(1))
                .andExpect(jsonPath("$.campaigns[0].galleryCount").value(1))
                .andExpect(jsonPath("$.campaigns[0].personasCount").value(2))
                .andExpect(jsonPath("$.campaigns[0].deitiesCount").value(1))
                .andExpect(jsonPath("$.campaigns[0].locationsCount").value(2))
                .andExpect(jsonPath("$.campaigns[0].mapsCount").value(1))
                .andExpect(jsonPath("$.campaigns[0].factionsCount").value(1))
                .andExpect(jsonPath("$.campaigns[0].npcsCount").value(2))
                .andExpect(jsonPath("$.campaigns[0].customBeastsCount").value(1))
                .andExpect(jsonPath("$.campaigns[0].contractsCount").value(1));
    }

    @Test
    @DisplayName("DELETE /api/users/me retorna 403 em senha incorreta e bloqueia com 429 na 3ª tentativa")
    void deleteAccount_wrongPasswordTriggersRateLimit() throws Exception {
        User user = createUser("rl_user", Role.ROLE_USER);
        String token = jwtService.generateToken(user);
        DeleteAccountRequest wrongReq = new DeleteAccountRequest("WrongPass!", user.getEmail());

        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongReq)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongReq)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongReq)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        // Usuário continua existindo
        assertThat(userRepository.existsById(user.getId())).isTrue();
    }

    @Test
    @DisplayName("DELETE /api/users/me com senha correta e e-mail divergente retorna 400 e devolve a tentativa (sem bloquear)")
    void deleteAccount_emailMismatchReleasesAttemptAndReturns400() throws Exception {
        User user = createUser("mismatch_user", Role.ROLE_USER);
        String token = jwtService.generateToken(user);
        DeleteAccountRequest wrongPassReq = new DeleteAccountRequest("WrongPass!", user.getEmail());

        // 2 tentativas com senha errada -> attemptCount = 2
        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongPassReq)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongPassReq)))
                .andExpect(status().isForbidden());

        // 3ª chamada com senha CORRETA mas e-mail errado -> 400 Bad Request (não 429) e contador continua em 2
        DeleteAccountRequest wrongEmailReq = new DeleteAccountRequest("Secret123!", "outro@chronicles.com");
        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongEmailReq)))
                .andExpect(status().isBadRequest());

        var attempt = deletionAttemptRepository.findById(user.getId()).orElseThrow();
        assertThat(attempt.getAttemptCount()).isEqualTo(2);
        assertThat(attempt.getBlockedUntil()).isNull();
        assertThat(userRepository.existsById(user.getId())).isTrue();
    }

    @Test
    @DisplayName("DELETE /api/users/me remove conta, desvincula fichas de terceiros sem erro Hibernate, limpa mídias/PII e invalida JWT após re-registro")
    void deleteAccount_fullFlowAndZombieJwtProtection() throws Exception {
        User dm = createUser("dm_del", Role.ROLE_USER);
        User otherPlayer = createUser("pl_del", Role.ROLE_USER);
        String originalEmail = dm.getEmail();
        String originalToken = jwtService.generateToken(dm);

        Campaign dmCampaign = campaignRepository.save(Campaign.builder()
                .dm(dm)
                .name("Mesa do Adeus")
                .inviteCode("DEL" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .isActive(true)
                .build());

        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(dmCampaign.getId(), otherPlayer.getId()))
                .campaign(dmCampaign)
                .user(otherPlayer)
                .build());

        // Personagem de outro jogador em estado pendente de revisão na campanha do Mestre
        Character otherChar = characterRepository.save(Character.builder()
                .user(otherPlayer)
                .campaignId(dmCampaign.getId())
                .name("Theron")
                .race("Elfo")
                .classKit("Mago")
                .currentLevel(3)
                .sheet(new CharacterSheet())
                .proposedSheet(new CharacterSheet())
                .isPendingReview(true)
                .isCampaignEntryPending(true)
                .build());

        CharacterReviewTicket otherPendingTicket = ticketRepository.save(CharacterReviewTicket.builder()
                .character(otherChar)
                .campaignId(dmCampaign.getId())
                .player(otherPlayer)
                .status(ReviewTicketStatus.PENDING)
                .changes(JsonNodeFactory.instance.objectNode())
                .build());

        // Mídias: 1 pessoal + 1 de campanha
        ProcessedImage fakeImg = new ProcessedImage(new byte[]{1, 2, 3}, "image/png", "png", 10, 10);
        MediaAsset personalAsset = mediaAssetService.reserve(dm.getId(), null, fakeImg);
        MediaAsset campaignAsset = mediaAssetService.reserve(dm.getId(), dmCampaign.getId(), fakeImg);

        // PII residual em login_attempts (por email e por username)
        loginAttemptRepository.save(LoginAttempt.builder()
                .ipAddress("127.0.0.1")
                .identifier(dm.getEmail().toLowerCase())
                .attemptCount(1)
                .firstAttemptAt(Instant.now())
                .lastAttemptAt(Instant.now())
                .build());
        loginAttemptRepository.save(LoginAttempt.builder()
                .ipAddress("127.0.0.1")
                .identifier(dm.getActualUsername().toLowerCase())
                .attemptCount(1)
                .firstAttemptAt(Instant.now())
                .lastAttemptAt(Instant.now())
                .build());

        // Notificações órfãs em campanha de terceiro (REVIEW_REQUESTED e INVITE_RECEIVED/INVITE_DECLINED)
        Campaign foreignCampaign = campaignRepository.save(Campaign.builder()
                .dm(otherPlayer)
                .name("Mesa de Terceiro")
                .inviteCode("FOR" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .isActive(true)
                .build());

        Character dmCharInForeign = characterRepository.save(Character.builder()
                .user(dm)
                .campaignId(foreignCampaign.getId())
                .name("Bardo Viajante")
                .race("Humano")
                .classKit("Bardo")
                .currentLevel(2)
                .sheet(new CharacterSheet())
                .isPendingReview(true)
                .build());

        CharacterReviewTicket dmTicketInForeign = ticketRepository.save(CharacterReviewTicket.builder()
                .character(dmCharInForeign)
                .campaignId(foreignCampaign.getId())
                .player(dm)
                .status(ReviewTicketStatus.PENDING)
                .changes(JsonNodeFactory.instance.objectNode())
                .build());

        Notification orphanReviewNotif = notificationRepository.save(Notification.builder()
                .recipientUserId(otherPlayer.getId())
                .actorUserId(dm.getId())
                .campaignId(foreignCampaign.getId())
                .refId(dmTicketInForeign.getId())
                .type(NotificationType.REVIEW_REQUESTED)
                .read(false)
                .createdAt(Instant.now())
                .build());

        CampaignInvite dmInviteInForeign = campaignInviteRepository.save(CampaignInvite.builder()
                .campaign(foreignCampaign)
                .invitee(dm)
                .invitedBy(otherPlayer)
                .status(CampaignInviteStatus.DECLINED)
                .createdAt(Instant.now())
                .build());

        Notification orphanInviteReceivedNotif = notificationRepository.save(Notification.builder()
                .recipientUserId(otherPlayer.getId())
                .actorUserId(dm.getId())
                .campaignId(foreignCampaign.getId())
                .refId(dmInviteInForeign.getId())
                .type(NotificationType.INVITE_RECEIVED)
                .read(false)
                .createdAt(Instant.now())
                .build());

        Notification orphanInviteDeclinedNotif = notificationRepository.save(Notification.builder()
                .recipientUserId(otherPlayer.getId())
                .actorUserId(dm.getId())
                .campaignId(foreignCampaign.getId())
                .refId(dmInviteInForeign.getId())
                .type(NotificationType.INVITE_DECLINED)
                .read(false)
                .createdAt(Instant.now())
                .build());

        // Notificação informativa legítima em campanha de terceiro deve sobreviver com actor_user_id = NULL
        Notification survivingJoinedNotif = notificationRepository.save(Notification.builder()
                .recipientUserId(otherPlayer.getId())
                .actorUserId(dm.getId())
                .campaignId(foreignCampaign.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(false)
                .createdAt(Instant.now())
                .build());

        // Contadores de rate limit adicionais (join, invite, media_upload)
        joinAttemptRepository.save(JoinAttempt.builder()
                .userId(dm.getId())
                .attemptCount(1)
                .firstAttemptAt(Instant.now())
                .lastAttemptAt(Instant.now())
                .build());
        InviteAttempt dmInviteAttempt = inviteAttemptRepository.save(InviteAttempt.builder()
                .userId(dm.getId())
                .createdAt(Instant.now())
                .build());
        MediaUploadAttempt dmUploadAttempt = mediaUploadAttemptRepository.save(MediaUploadAttempt.builder()
                .userId(dm.getId())
                .createdAt(Instant.now())
                .build());

        // Feedback enviado pelo usuário deve sobreviver de forma anônima (user_id = NULL)
        UUID feedbackId = UUID.randomUUID();
        createdFeedbackIds.add(feedbackId);
        jdbcTemplate.update(
                "INSERT INTO feedbacks (id, user_id, feedback_type, message, status) VALUES (?, ?, 'SUGGESTION', 'Ótimo sistema!', 'PENDING')",
                feedbackId, dm.getId()
        );

        // Executa exclusão com e-mail em maiúsculas para testar normalização case-insensitive
        DeleteAccountRequest deleteReq = new DeleteAccountRequest("Secret123!", originalEmail.toUpperCase());
        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + originalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(deleteReq)))
                .andExpect(status().isNoContent());

        // 1. Usuário e campanha removidos
        assertThat(userRepository.existsById(dm.getId())).isFalse();
        assertThat(campaignRepository.existsById(dmCampaign.getId())).isFalse();

        // 2. Personagem do outro jogador preservado, desvinculado e sem flags pendentes
        Character reloadedOther = characterRepository.findById(otherChar.getId()).orElseThrow();
        assertThat(reloadedOther.getCampaignId()).isNull();
        assertThat(reloadedOther.getIsPendingReview()).isFalse();
        assertThat(reloadedOther.getIsCampaignEntryPending()).isFalse();
        assertThat(reloadedOther.getProposedSheet()).isNull();

        // Ticket do outro jogador resolvido como REJECTED com reviewer_id = null
        CharacterReviewTicket reloadedTicket = ticketRepository.findById(otherPendingTicket.getId()).orElseThrow();
        assertThat(reloadedTicket.getStatus()).isEqualTo(ReviewTicketStatus.REJECTED);
        assertThat(reloadedTicket.getReviewer()).isNull();

        // 3. Mídias removidas do banco e do storage exatamente uma vez cada
        assertThat(mediaAssetRepository.existsById(personalAsset.getId())).isFalse();
        assertThat(mediaAssetRepository.existsById(campaignAsset.getId())).isFalse();
        verify(fileStorageService, times(1)).remove(personalAsset.getStorageKey());
        verify(fileStorageService, times(1)).remove(campaignAsset.getStorageKey());

        // 4. PIIs, contadores de tentativas, notificações órfãs e anonimização de feedbacks validados
        assertThat(loginAttemptRepository.findByIpAddressAndIdentifier("127.0.0.1", dm.getEmail().toLowerCase())).isEmpty();
        assertThat(loginAttemptRepository.findByIpAddressAndIdentifier("127.0.0.1", dm.getActualUsername().toLowerCase())).isEmpty();
        assertThat(deletionAttemptRepository.existsById(dm.getId())).isFalse();
        assertThat(joinAttemptRepository.existsById(dm.getId())).isFalse();
        assertThat(inviteAttemptRepository.existsById(dmInviteAttempt.getId())).isFalse();
        assertThat(mediaUploadAttemptRepository.existsById(dmUploadAttempt.getId())).isFalse();

        assertThat(notificationRepository.existsById(orphanReviewNotif.getId())).isFalse();
        assertThat(notificationRepository.existsById(orphanInviteReceivedNotif.getId())).isFalse();
        assertThat(notificationRepository.existsById(orphanInviteDeclinedNotif.getId())).isFalse();
        Notification reloadedJoinedNotif = notificationRepository.findById(survivingJoinedNotif.getId()).orElseThrow();
        assertThat(reloadedJoinedNotif.getActorUserId()).isNull();

        Integer feedbackCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM feedbacks WHERE id = ? AND user_id IS NULL",
                Integer.class,
                feedbackId
        );
        assertThat(feedbackCount).isEqualTo(1);

        // 5. Proteção contra JWT zumbi: recadastrar mesmo e-mail e tentar usar o JWT antigo deve falhar
        RegisterRequest reregister = new RegisterRequest("re_" + UUID.randomUUID().toString().substring(0, 8), originalEmail, "NovaSenha123!");
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reregister)))
                .andExpect(status().isCreated());

        User reregistered = userRepository.findByEmail(originalEmail).orElseThrow();
        createdUserIds.add(reregistered.getId());

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + originalToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DELETE /api/users/me bloqueia com 409 Conflict se for o único ROLE_ADMIN ativo")
    void deleteAccount_blocksLastActiveAdmin() throws Exception {
        // Garante isolamento: desativa temporariamente outros admins se existirem no banco de teste
        List<UUID> otherAdminIds = jdbcTemplate.queryForList(
                "SELECT id FROM users WHERE role = 'ROLE_ADMIN' AND is_active = TRUE", UUID.class);
        if (!otherAdminIds.isEmpty()) {
            for (UUID aid : otherAdminIds) {
                jdbcTemplate.update("UPDATE users SET is_active = FALSE WHERE id = ?", aid);
            }
        }

        try {
            User soleAdmin = createUser("sole_adm", Role.ROLE_ADMIN);
            String token = jwtService.generateToken(soleAdmin);
            DeleteAccountRequest req = new DeleteAccountRequest("Secret123!", soleAdmin.getEmail());

            mockMvc.perform(delete("/api/users/me")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isConflict());

            assertThat(userRepository.existsById(soleAdmin.getId())).isTrue();
            assertThat(deletionAttemptRepository.existsById(soleAdmin.getId())).isFalse();
        } finally {
            for (UUID aid : otherAdminIds) {
                jdbcTemplate.update("UPDATE users SET is_active = TRUE WHERE id = ?", aid);
            }
        }
    }
}
