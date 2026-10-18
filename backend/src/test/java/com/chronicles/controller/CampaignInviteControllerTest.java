package com.chronicles.controller;

import com.chronicles.domain.CampaignInvite;
import com.chronicles.domain.CampaignInviteStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.campaign.AddPlayerRequest;
import com.chronicles.dto.campaign.CampaignRequest;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.dto.invite.InviteSentResponse;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignPlayerRepository;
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

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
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
}
