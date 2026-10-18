package com.chronicles.controller;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignInvite;
import com.chronicles.domain.CampaignInviteStatus;
import com.chronicles.domain.CampaignPlayer;
import com.chronicles.domain.CampaignPlayerId;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.campaign.AddPlayerRequest;
import com.chronicles.dto.campaign.CampaignRequest;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.dto.invite.InviteSentResponse;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class CampaignInviteControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignInviteRepository campaignInviteRepository;

    @Autowired
    private CampaignPlayerRepository campaignPlayerRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EntityManager entityManager;

    private User dmUser;
    private String dmToken;

    private User playerUser;
    private String playerToken;

    private UUID campaignId;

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

        playerUser = userRepository.save(User.builder()
                .username("player_" + unique)
                .email("player_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        playerToken = "Bearer " + jwtService.generateToken(playerUser);

        CampaignRequest campaignRequest = CampaignRequest.builder()
                .name("Crônicas de Arton")
                .subtitulo("A Vingança dos Deuses")
                .universo("Medieval / Tormenta")
                .currentAct("Ato I")
                .lore("Em tempos remotos...")
                .build();

        MvcResult createResult = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(campaignRequest)))
                .andExpect(status().isCreated())
                .andReturn();
        campaignId = UUID.fromString(objectMapper.readTree(createResult.getResponse().getContentAsString())
                .get("id").asText());
    }

    private String inviteBody(String email) throws Exception {
        return objectMapper.writeValueAsString(InviteRequest.builder().email(email).build());
    }

    private MvcResult invite(String token, String email) throws Exception {
        return mockMvc.perform(post("/api/campaigns/" + campaignId + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(email)))
                .andReturn();
    }

    @Test
    @DisplayName("Invites: DM invites by e-mail, invitee sees it without DM e-mail, accepts and becomes player")
    void shouldInviteAcceptAndBecomePlayerEndToEnd() throws Exception {
        String messyEmail = "  " + playerUser.getEmail().toUpperCase() + "  ";

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(messyEmail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(InviteSentResponse.UNIFORM_MESSAGE));

        // the e-mail invite never enrolls the player directly (FR-INV-06)
        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, playerUser.getId())).isFalse();

        MvcResult listResult = mockMvc.perform(get("/api/invites")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].campaignName").value("Crônicas de Arton"))
                .andExpect(jsonPath("$[0].dmName").value(dmUser.getDisplayName()))
                .andReturn();

        String body = listResult.getResponse().getContentAsString();
        assertThat(body).doesNotContain(dmUser.getEmail());
        assertThat(body).doesNotContain("mail");

        String inviteId = objectMapper.readTree(body).get(0).get("id").asText();

        mockMvc.perform(post("/api/invites/" + inviteId + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/campaigns").param("role", "player")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(campaignId.toString())));

        CampaignInvite stored = campaignInviteRepository.findById(UUID.fromString(inviteId)).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(CampaignInviteStatus.ACCEPTED);
        assertThat(stored.getRespondedAt()).isNotNull();
    }

    @Test
    @DisplayName("Invites: unknown e-mail gets the exact same response as a registered e-mail and writes nothing")
    void shouldAnswerUniformlyForExistingAndUnknownEmail() throws Exception {
        long before = campaignInviteRepository.count();

        MvcResult unknown = invite(dmToken, "ninguem_" + UUID.randomUUID() + "@chronicles.com");
        long afterUnknown = campaignInviteRepository.count();

        MvcResult known = invite(dmToken, playerUser.getEmail());
        long afterKnown = campaignInviteRepository.count();

        assertThat(unknown.getResponse().getStatus()).isEqualTo(200);
        assertThat(known.getResponse().getStatus()).isEqualTo(200);
        assertThat(unknown.getResponse().getContentAsString())
                .isEqualTo(known.getResponse().getContentAsString());

        assertThat(afterUnknown).isEqualTo(before);
        assertThat(afterKnown).isEqualTo(before + 1);

        // re-inviting the same user keeps the same uniform body and does not duplicate the PENDING row
        MvcResult again = invite(dmToken, playerUser.getEmail());
        assertThat(again.getResponse().getStatus()).isEqualTo(200);
        assertThat(again.getResponse().getContentAsString()).isEqualTo(known.getResponse().getContentAsString());
        assertThat(campaignInviteRepository.count()).isEqualTo(before + 1);
    }

    @Test
    @DisplayName("Invites: inviting the DM answers 400 and inviting an existing player answers 409")
    void shouldRejectInvitingDmAndExistingPlayer() throws Exception {
        MvcResult dmResult = invite(dmToken, dmUser.getEmail());
        assertThat(dmResult.getResponse().getStatus()).isEqualTo(400);

        // player enrolls through the accept flow, then is invited again
        invite(dmToken, playerUser.getEmail());
        List<CampaignInvite> all = campaignInviteRepository.findAll();
        CampaignInvite pending = all.stream()
                .filter(i -> i.getInvitee().getId().equals(playerUser.getId()))
                .findFirst().orElseThrow();
        mockMvc.perform(post("/api/invites/" + pending.getId() + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isNoContent());

        MvcResult playerResult = invite(dmToken, playerUser.getEmail());
        assertThat(playerResult.getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    @DisplayName("Invites: a user who is neither DM nor admin gets 403 and nothing is stored")
    void shouldForbidNonDmFromInviting() throws Exception {
        long before = campaignInviteRepository.count();

        MvcResult result = invite(playerToken, dmUser.getEmail());

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        assertThat(campaignInviteRepository.count()).isEqualTo(before);
    }

    // ---------------------------------------------------------------- Task 2: decline, expiry, /join

    private JsonNode createCampaignAsDm(String name) throws Exception {
        CampaignRequest request = CampaignRequest.builder().name(name).universo("Medieval / Tormenta").build();
        MvcResult result = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private void invitePlayerTo(UUID targetCampaignId) throws Exception {
        mockMvc.perform(post("/api/campaigns/" + targetCampaignId + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(playerUser.getEmail())))
                .andExpect(status().isOk());
    }

    private UUID pendingInviteId(UUID targetCampaignId) {
        return campaignInviteRepository
                .findFirstByCampaignIdAndInviteeIdAndStatus(targetCampaignId, playerUser.getId(), CampaignInviteStatus.PENDING)
                .orElseThrow()
                .getId();
    }

    /** Move created_at do convite para o passado (relógio real, com margem de 1 minuto nas bordas). */
    private void backdate(UUID inviteId, Duration age) {
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE campaign_invites SET created_at = :t WHERE id = :id")
                .setParameter("t", Instant.now().minus(age))
                .setParameter("id", inviteId)
                .executeUpdate();
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    @DisplayName("Invites: accepting a 24h+1min old invite answers 410 and leaves it PENDING; 23h59m is accepted")
    void shouldRejectExpiredInviteOnAcceptAndAcceptAlmostExpiredOne() throws Exception {
        invitePlayerTo(campaignId);
        UUID expiredId = pendingInviteId(campaignId);
        backdate(expiredId, Duration.ofHours(24).plusMinutes(1));

        mockMvc.perform(post("/api/invites/" + expiredId + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isGone());

        CampaignInvite stillPending = campaignInviteRepository.findById(expiredId).orElseThrow();
        assertThat(stillPending.getStatus()).isEqualTo(CampaignInviteStatus.PENDING);
        assertThat(stillPending.getRespondedAt()).isNull();
        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, playerUser.getId())).isFalse();

        UUID otherCampaignId = UUID.fromString(createCampaignAsDm("Campanha Quase Expirada").get("id").asText());
        invitePlayerTo(otherCampaignId);
        UUID almostId = pendingInviteId(otherCampaignId);
        backdate(almostId, Duration.ofHours(23).plusMinutes(59));

        mockMvc.perform(post("/api/invites/" + almostId + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isNoContent());
        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(otherCampaignId, playerUser.getId())).isTrue();
    }

    @Test
    @DisplayName("Invites: list omits the 24h+1min old invite and still shows the 23h59m one")
    void shouldOmitExpiredInvitesFromList() throws Exception {
        invitePlayerTo(campaignId);
        UUID expiredId = pendingInviteId(campaignId);
        backdate(expiredId, Duration.ofHours(24).plusMinutes(1));

        mockMvc.perform(get("/api/invites").header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        UUID otherCampaignId = UUID.fromString(createCampaignAsDm("Campanha Ainda Valida").get("id").asText());
        invitePlayerTo(otherCampaignId);
        backdate(pendingInviteId(otherCampaignId), Duration.ofHours(23).plusMinutes(59));

        mockMvc.perform(get("/api/invites").header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].campaignId").value(otherCampaignId.toString()));
    }

    @Test
    @DisplayName("Invites: list is [] without invites and ordered newest first with two invites")
    void shouldReturnEmptyListAndOrderNewestFirst() throws Exception {
        mockMvc.perform(get("/api/invites").header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        invitePlayerTo(campaignId);
        UUID olderId = pendingInviteId(campaignId);
        backdate(olderId, Duration.ofHours(2));

        UUID secondCampaignId = UUID.fromString(createCampaignAsDm("Campanha Mais Recente").get("id").asText());
        invitePlayerTo(secondCampaignId);
        backdate(pendingInviteId(secondCampaignId), Duration.ofHours(1));

        mockMvc.perform(get("/api/invites").header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].campaignId").value(secondCampaignId.toString()))
                .andExpect(jsonPath("$[1].campaignId").value(campaignId.toString()));
    }

    @Test
    @DisplayName("Invites: decline answers 204 and marks DECLINED; accepting a DECLINED invite answers 409")
    void shouldDeclineInvite() throws Exception {
        invitePlayerTo(campaignId);
        UUID inviteId = pendingInviteId(campaignId);

        mockMvc.perform(post("/api/invites/" + inviteId + "/decline")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isNoContent());

        CampaignInvite declined = campaignInviteRepository.findById(inviteId).orElseThrow();
        assertThat(declined.getStatus()).isEqualTo(CampaignInviteStatus.DECLINED);
        assertThat(declined.getRespondedAt()).isNotNull();
        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, playerUser.getId())).isFalse();

        mockMvc.perform(post("/api/invites/" + inviteId + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Invites: accepting or declining another user's invite answers 404")
    void shouldAnswer404ForForeignInvite() throws Exception {
        invitePlayerTo(campaignId);
        UUID inviteId = pendingInviteId(campaignId);

        mockMvc.perform(post("/api/invites/" + inviteId + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/invites/" + inviteId + "/decline")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound());

        CampaignInvite untouched = campaignInviteRepository.findById(inviteId).orElseThrow();
        assertThat(untouched.getStatus()).isEqualTo(CampaignInviteStatus.PENDING);
    }

    @Test
    @DisplayName("Invites: POST /api/campaigns/join still enrolls the user and a second join answers 409")
    void shouldStillJoinByInviteCode() throws Exception {
        JsonNode created = createCampaignAsDm("Campanha por Codigo");
        String code = created.get("inviteCode").asText();
        String codeCampaignId = created.get("id").asText();
        String joinBody = objectMapper.writeValueAsString(AddPlayerRequest.builder().inviteCode(code).build());

        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(joinBody))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/campaigns").param("role", "player")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(codeCampaignId)));

        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(joinBody))
                .andExpect(status().isConflict());
    }

    // ---------------------------------------------------------------- Plan 03 Task 1: rules, limits, pending list, cancel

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

    private User newAdmin() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.builder()
                .username("admin_" + unique)
                .email("admin_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_ADMIN)
                .isActive(true)
                .build());
    }

    private CampaignInvite seedPending(UUID targetCampaignId, User invitee) {
        Campaign campaign = campaignRepository.findById(targetCampaignId).orElseThrow();
        return campaignInviteRepository.save(CampaignInvite.builder()
                .campaign(campaign)
                .invitee(invitee)
                .invitedBy(dmUser)
                .status(CampaignInviteStatus.PENDING)
                .createdAt(Instant.now())
                .build());
    }

    private void seedPlayers(UUID targetCampaignId, int count) {
        Campaign campaign = campaignRepository.findById(targetCampaignId).orElseThrow();
        for (int i = 0; i < count; i++) {
            User u = newUser("seed");
            campaignPlayerRepository.save(CampaignPlayer.builder()
                    .id(new CampaignPlayerId(targetCampaignId, u.getId()))
                    .campaign(campaign)
                    .user(u)
                    .build());
        }
    }

    private long countPending() {
        return campaignInviteRepository.findAll().stream()
                .filter(i -> i.getCampaign().getId().equals(campaignId))
                .filter(i -> i.getStatus() == CampaignInviteStatus.PENDING)
                .count();
    }

    private long countAuditLines(CapturedOutput output) {
        return java.util.regex.Pattern.compile("\\[ADMIN-AUDIT\\]").matcher(output.getAll()).results().count();
    }

    @Test
    @DisplayName("Invites: existing new invitee, unknown e-mail and already-pending invitee get identical status and body")
    void shouldAnswerIdenticallyForThreeCases() throws Exception {
        MvcResult fresh = invite(dmToken, playerUser.getEmail());
        MvcResult unknown = invite(dmToken, "nobody_" + UUID.randomUUID() + "@chronicles.com");
        MvcResult alreadyPending = invite(dmToken, playerUser.getEmail());

        assertThat(fresh.getResponse().getStatus()).isEqualTo(200);
        assertThat(unknown.getResponse().getStatus()).isEqualTo(200);
        assertThat(alreadyPending.getResponse().getStatus()).isEqualTo(200);
        assertThat(unknown.getResponse().getContentAsString()).isEqualTo(fresh.getResponse().getContentAsString());
        assertThat(alreadyPending.getResponse().getContentAsString()).isEqualTo(fresh.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("Invites: after a decline the DM re-invites at once and a new PENDING sits beside the DECLINED row")
    void shouldReinviteImmediatelyAfterDecline() throws Exception {
        invite(dmToken, playerUser.getEmail());
        UUID firstId = pendingInviteId(campaignId);
        mockMvc.perform(post("/api/invites/" + firstId + "/decline")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isNoContent());

        MvcResult again = invite(dmToken, playerUser.getEmail());
        assertThat(again.getResponse().getStatus()).isEqualTo(200);

        List<CampaignInvite> rows = campaignInviteRepository.findAll().stream()
                .filter(i -> i.getInvitee().getId().equals(playerUser.getId())
                        && i.getCampaign().getId().equals(campaignId))
                .toList();
        assertThat(rows).hasSize(2);
        assertThat(rows).extracting(CampaignInvite::getStatus)
                .containsExactlyInAnyOrder(CampaignInviteStatus.DECLINED, CampaignInviteStatus.PENDING);
    }

    @Test
    @DisplayName("Invites: a PENDING older than 24h is CANCELLED and replaced by a new PENDING in the same call")
    void shouldReplaceExpiredPending() throws Exception {
        invite(dmToken, playerUser.getEmail());
        UUID oldId = pendingInviteId(campaignId);
        backdate(oldId, Duration.ofHours(25));

        MvcResult again = invite(dmToken, playerUser.getEmail());
        assertThat(again.getResponse().getStatus()).isEqualTo(200);

        CampaignInvite old = campaignInviteRepository.findById(oldId).orElseThrow();
        assertThat(old.getStatus()).isEqualTo(CampaignInviteStatus.CANCELLED);
        assertThat(old.getRespondedAt()).isNotNull();
        List<CampaignInvite> pending = campaignInviteRepository.findAll().stream()
                .filter(i -> i.getInvitee().getId().equals(playerUser.getId())
                        && i.getStatus() == CampaignInviteStatus.PENDING)
                .toList();
        assertThat(pending).hasSize(1);
        assertThat(pending.get(0).getId()).isNotEqualTo(oldId);
    }

    @Test
    @DisplayName("Invites: with 9 pending the 10th is created; with 10 pending the 11th answers 409 and creates nothing")
    void shouldCapPendingInvitesAtTen() throws Exception {
        for (int i = 0; i < 9; i++) {
            seedPending(campaignId, newUser("inv"));
        }
        MvcResult tenth = invite(dmToken, playerUser.getEmail());
        assertThat(tenth.getResponse().getStatus()).isEqualTo(200);
        assertThat(countPending()).isEqualTo(10);

        User eleventh = newUser("eleventh");
        MvcResult blocked = invite(dmToken, eleventh.getEmail());
        assertThat(blocked.getResponse().getStatus()).isEqualTo(409);
        assertThat(blocked.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("Esta campanha já tem 10 convites pendentes. Cancele um convite ou aguarde a resposta.");
        assertThat(countPending()).isEqualTo(10);
    }

    @Test
    @DisplayName("Invites: with 10 players the invite answers 409 for an existing and for an unknown e-mail alike")
    void shouldCapPlayersAtTenIndependentlyOfEmail() throws Exception {
        seedPlayers(campaignId, 10);

        MvcResult existing = invite(dmToken, playerUser.getEmail());
        MvcResult unknown = invite(dmToken, "nobody_" + UUID.randomUUID() + "@chronicles.com");

        assertThat(existing.getResponse().getStatus()).isEqualTo(409);
        assertThat(unknown.getResponse().getStatus()).isEqualTo(409);
        assertThat(existing.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("Esta campanha já tem 10 jogadores. Remova um jogador para convidar mais.");
        assertThat(unknown.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("Esta campanha já tem 10 jogadores. Remova um jogador para convidar mais.");
        assertThat(countPending()).isZero();
    }

    @Test
    @DisplayName("Invites: DM lists pending invites newest first with all fields; empty list is []; player gets 403")
    void shouldListPendingInvitesForDm() throws Exception {
        mockMvc.perform(get("/api/campaigns/" + campaignId + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        User other = newUser("other");
        CampaignInvite older = seedPending(campaignId, other);
        backdate(older.getId(), Duration.ofHours(2));
        invite(dmToken, playerUser.getEmail());

        mockMvc.perform(get("/api/campaigns/" + campaignId + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].inviteeUserId").value(playerUser.getId().toString()))
                .andExpect(jsonPath("$[0].inviteeName").value(playerUser.getDisplayName()))
                .andExpect(jsonPath("$[0].inviteeEmail").value(playerUser.getEmail()))
                .andExpect(jsonPath("$[0].id").exists())
                .andExpect(jsonPath("$[0].createdAt").exists())
                .andExpect(jsonPath("$[0].expiresAt").exists())
                .andExpect(jsonPath("$[1].inviteeUserId").value(other.getId().toString()));

        mockMvc.perform(get("/api/campaigns/" + campaignId + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Invites: DM cancels a pending invite (204), a second cancel answers 409, foreign campaign path answers 404")
    void shouldCancelPendingInvite() throws Exception {
        invite(dmToken, playerUser.getEmail());
        UUID inviteId = pendingInviteId(campaignId);

        UUID otherCampaignId = UUID.fromString(createCampaignAsDm("Outra Campanha").get("id").asText());
        mockMvc.perform(delete("/api/campaigns/" + otherCampaignId + "/invites/" + inviteId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/invites/" + inviteId)
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/invites/" + inviteId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        CampaignInvite cancelled = campaignInviteRepository.findById(inviteId).orElseThrow();
        assertThat(cancelled.getStatus()).isEqualTo(CampaignInviteStatus.CANCELLED);
        assertThat(cancelled.getRespondedAt()).isNotNull();

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/invites/" + inviteId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Invites: foreign admin invite is audited once with ids only; unknown e-mail logs none; DM invite is not audited")
    void shouldAuditForeignAdminInviteWithoutEmail(CapturedOutput output) throws Exception {
        User admin = newAdmin();
        String adminToken = "Bearer " + jwtService.generateToken(admin);
        String unknownEmail = "ghost_" + UUID.randomUUID() + "@chronicles.com";

        invite(dmToken, playerUser.getEmail());
        assertThat(countAuditLines(output)).isZero();

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(playerUser.getEmail())))
                .andExpect(status().isOk());
        assertThat(countAuditLines(output)).isEqualTo(1);
        assertThat(output.getAll()).contains("[ADMIN-AUDIT] action=INVITE adminId=" + admin.getId()
                + " campaignId=" + campaignId + " targetUserId=" + playerUser.getId());

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(unknownEmail)))
                .andExpect(status().isOk());
        assertThat(countAuditLines(output)).isEqualTo(2);
        assertThat(output.getAll()).contains("action=INVITE adminId=" + admin.getId()
                + " campaignId=" + campaignId + " targetUserId=none");
        assertThat(output.getAll()).doesNotContain(unknownEmail);
        assertThat(output.getAll()).doesNotContain(playerUser.getEmail());
    }

    @Test
    @DisplayName("Invites: foreign admin cancelling an invite is audited as CANCEL_INVITE")
    void shouldAuditForeignAdminCancel(CapturedOutput output) throws Exception {
        User admin = newAdmin();
        String adminToken = "Bearer " + jwtService.generateToken(admin);
        invite(dmToken, playerUser.getEmail());
        UUID inviteId = pendingInviteId(campaignId);

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/invites/" + inviteId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        assertThat(output.getAll()).contains("[ADMIN-AUDIT] action=CANCEL_INVITE adminId=" + admin.getId()
                + " campaignId=" + campaignId + " targetUserId=" + playerUser.getId());
    }
}
