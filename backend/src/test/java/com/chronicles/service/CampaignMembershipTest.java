package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignPlayer;
import com.chronicles.domain.CampaignPlayerId;
import com.chronicles.domain.Character;
import com.chronicles.domain.CharacterReviewTicket;
import com.chronicles.domain.ReviewTicketStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.AttributeRow;
import com.chronicles.domain.jsonb.CharacterAttributes;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.campaign.AddPlayerRequest;
import com.chronicles.dto.campaign.CampaignRequest;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.CharacterReviewTicketRepository;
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
class CampaignMembershipTest {

    private static final String SYSTEM_FEEDBACK = "Pedido descartado: o personagem ficou sem campanha.";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CharacterRepository characterRepository;
    @Autowired private CampaignRepository campaignRepository;
    @Autowired private CampaignPlayerRepository campaignPlayerRepository;
    @Autowired private CharacterReviewTicketRepository ticketRepository;
    @Autowired private JwtService jwtService;
    @Autowired private EntityManager entityManager;

    private User dm;
    private String dmToken;
    private User playerA;
    private String tokenA;
    private User playerB;
    private String tokenB;
    private User outsider;
    private String outsiderToken;

    private UUID campaignId;
    private String inviteCode;

    private User newUser(String prefix, String unique) {
        return userRepository.save(User.builder()
                .username(prefix + "_" + unique)
                .email(prefix + "_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
    }

    private String token(User u) {
        return "Bearer " + jwtService.generateToken(u);
    }

    @BeforeEach
    void setUp() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        dm = newUser("dm", unique);
        dmToken = token(dm);
        playerA = newUser("pa", unique);
        tokenA = token(playerA);
        playerB = newUser("pb", unique);
        tokenB = token(playerB);
        outsider = newUser("out", unique);
        outsiderToken = token(outsider);

        String body = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                CampaignRequest.builder().name("Arton").subtitulo("s").universo("u").build())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        campaignId = UUID.fromString(objectMapper.readTree(body).get("id").asText());
        inviteCode = objectMapper.readTree(body).get("inviteCode").asText();
    }

    private void enroll(User user) {
        Campaign campaign = campaignRepository.findById(campaignId).orElseThrow();
        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(campaignId, user.getId()))
                .campaign(campaign)
                .user(user)
                .build());
    }

    private Character newCharacter(User owner, String name) {
        return characterRepository.save(Character.builder()
                .user(owner).campaignId(campaignId).name(name)
                .currentLevel(1).xp(0).sheet(CharacterSheet.builder().build()).build());
    }

    private void submitReview(User owner, String ownerToken, Character c) throws Exception {
        CharacterRequest submit = CharacterRequest.builder()
                .name(c.getName()).campaignId(campaignId)
                .attributes(CharacterAttributes.builder()
                        .forAttr(AttributeRow.builder().natural(14).build()).build())
                .build();
        mockMvc.perform(post("/api/characters/" + c.getId() + "/submit-review")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submit)))
                .andExpect(status().isOk());
    }

    private Character reload(Character c) {
        entityManager.flush();
        entityManager.clear();
        return characterRepository.findById(c.getId()).orElseThrow();
    }

    private int joinStatus(String code, String token) throws Exception {
        return mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(AddPlayerRequest.builder().inviteCode(code).build())))
                .andReturn().getResponse().getStatus();
    }

    private String currentCode() {
        entityManager.flush();
        entityManager.clear();
        return campaignRepository.findById(campaignId).orElseThrow().getInviteCode();
    }

    @Test
    @DisplayName("Remove: DM removes player, detaches only that player's characters, rotates code, clears session")
    void dmRemovesPlayerDetachesOnlyTheirCharacters() throws Exception {
        enroll(playerA);
        enroll(playerB);
        Character a1 = newCharacter(playerA, "Alfa Um");
        Character a2 = newCharacter(playerA, "Alfa Dois");
        Character b1 = newCharacter(playerB, "Beta");
        Character dmChar = newCharacter(dm, "Mestre NPC");
        submitReview(playerA, tokenA, a1);
        playerA.setLastCampaignPlayerSession(campaignId);
        userRepository.save(playerA);
        assertThat(ticketRepository.findByCharacterIdAndStatus(a1.getId(), ReviewTicketStatus.PENDING)).hasSize(1);

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + playerA.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        Character ra1 = reload(a1);
        assertThat(ra1.getCampaignId()).isNull();
        assertThat(ra1.getIsPendingReview()).isFalse();
        assertThat(ra1.getProposedSheet()).isNull();
        assertThat(reload(a2).getCampaignId()).isNull();
        assertThat(reload(b1).getCampaignId()).isEqualTo(campaignId);
        assertThat(reload(dmChar).getCampaignId()).isEqualTo(campaignId);

        List<CharacterReviewTicket> tickets = ticketRepository.findAllByPlayerIdOrderByCreatedAtDesc(playerA.getId());
        assertThat(tickets).hasSize(1);
        assertThat(tickets.get(0).getStatus()).isEqualTo(ReviewTicketStatus.REJECTED);
        assertThat(tickets.get(0).getDmFeedback()).isEqualTo(SYSTEM_FEEDBACK);

        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, playerA.getId())).isFalse();
        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, playerB.getId())).isTrue();
        assertThat(userRepository.findById(playerA.getId()).orElseThrow().getLastCampaignPlayerSession()).isNull();

        assertThat(currentCode()).isNotEqualTo(inviteCode);
        assertThat(joinStatus(inviteCode, tokenA)).isEqualTo(404);
    }

    @Test
    @DisplayName("Remove: keeps last_campaign_player_session when it points to another campaign")
    void removeKeepsSessionOfOtherCampaign() throws Exception {
        enroll(playerA);
        String otherBody = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                CampaignRequest.builder().name("Outra").subtitulo("s").universo("u").build())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID other = UUID.fromString(objectMapper.readTree(otherBody).get("id").asText());
        playerA.setLastCampaignPlayerSession(other);
        userRepository.save(playerA);

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + playerA.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        assertThat(userRepository.findById(playerA.getId()).orElseThrow().getLastCampaignPlayerSession()).isEqualTo(other);
    }

    @Test
    @DisplayName("Remove: guards for DM target, non-player, non-manager and repeated removal")
    void removeGuards() throws Exception {
        enroll(playerA);
        enroll(playerB);

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + dm.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("O Mestre não pode ser removido da campanha."));

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + outsider.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + playerB.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + playerB.getId())
                        .header(HttpHeaders.AUTHORIZATION, outsiderToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + playerA.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());
        Character other = newCharacter(playerB, "Beta");
        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + playerA.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound());
        assertThat(reload(other).getCampaignId()).isEqualTo(campaignId);
    }

    @Test
    @DisplayName("Remove: player without characters is removed with 204")
    void removePlayerWithoutCharacters() throws Exception {
        enroll(playerA);
        Character dmChar = newCharacter(dm, "Mestre NPC");

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + playerA.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        assertThat(reload(dmChar).getCampaignId()).isEqualTo(campaignId);
        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, playerA.getId())).isFalse();
    }

    @Test
    @DisplayName("Leave: player leaves, only own characters detached, code unchanged, session cleared")
    void playerLeaves() throws Exception {
        enroll(playerA);
        enroll(playerB);
        Character a1 = newCharacter(playerA, "Alfa");
        Character b1 = newCharacter(playerB, "Beta");
        submitReview(playerA, tokenA, a1);
        playerA.setLastCampaignPlayerSession(campaignId);
        userRepository.save(playerA);

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/me")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isNoContent());

        Character ra1 = reload(a1);
        assertThat(ra1.getCampaignId()).isNull();
        assertThat(ra1.getIsPendingReview()).isFalse();
        assertThat(ra1.getProposedSheet()).isNull();
        assertThat(reload(b1).getCampaignId()).isEqualTo(campaignId);

        List<CharacterReviewTicket> tickets = ticketRepository.findAllByPlayerIdOrderByCreatedAtDesc(playerA.getId());
        assertThat(tickets).hasSize(1);
        assertThat(tickets.get(0).getStatus()).isEqualTo(ReviewTicketStatus.REJECTED);
        assertThat(tickets.get(0).getDmFeedback()).isEqualTo(SYSTEM_FEEDBACK);

        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, playerA.getId())).isFalse();
        assertThat(userRepository.findById(playerA.getId()).orElseThrow().getLastCampaignPlayerSession()).isNull();
        assertThat(currentCode()).isEqualTo(inviteCode);
    }

    @Test
    @DisplayName("Leave: DM gets 400, outsider 404, leaving twice 404")
    void leaveGuards() throws Exception {
        enroll(playerA);

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/me")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("O Mestre não pode sair da própria campanha."));

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/me")
                        .header(HttpHeaders.AUTHORIZATION, outsiderToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/me")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/me")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Leave: player with no characters leaves with 204; unknown campaign is 404")
    void leaveWithoutCharactersAndUnknownCampaign() throws Exception {
        enroll(playerA);
        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/me")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/campaigns/" + UUID.randomUUID() + "/players/me")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Regenerate: two distinct 12-hex codes, only the latest works, non-DM is 403")
    void regenerateTwice() throws Exception {
        String first = objectMapper.readTree(mockMvc.perform(post("/api/campaigns/" + campaignId + "/invite-code/regenerate")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("inviteCode").asText();
        String second = objectMapper.readTree(mockMvc.perform(post("/api/campaigns/" + campaignId + "/invite-code/regenerate")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("inviteCode").asText();

        assertThat(first).matches("^[0-9A-F]{12}$");
        assertThat(second).matches("^[0-9A-F]{12}$");
        assertThat(first).isNotEqualTo(second);
        assertThat(first).isNotEqualTo(inviteCode);

        assertThat(joinStatus(inviteCode, tokenA)).isEqualTo(404);
        assertThat(joinStatus(first, tokenA)).isEqualTo(404);
        assertThat(joinStatus(second, tokenA)).isEqualTo(200);

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invite-code/regenerate")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invite-code/regenerate")
                        .header(HttpHeaders.AUTHORIZATION, outsiderToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Regenerate: campaign without players answers 200 and old code is 404")
    void regenerateWithoutPlayers() throws Exception {
        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invite-code/regenerate")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.players", hasSize(0)));
        assertThat(joinStatus(inviteCode, tokenA)).isEqualTo(404);
    }

    @Test
    @DisplayName("Delete campaign: pending tickets rejected with the same system feedback")
    void deleteCampaignRejectsPendingTickets() throws Exception {
        enroll(playerA);
        Character a1 = newCharacter(playerA, "Alfa");
        submitReview(playerA, tokenA, a1);

        mockMvc.perform(delete("/api/campaigns/" + campaignId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        List<CharacterReviewTicket> tickets = ticketRepository.findAllByPlayerIdOrderByCreatedAtDesc(playerA.getId());
        assertThat(tickets).hasSize(1);
        assertThat(tickets.get(0).getStatus()).isEqualTo(ReviewTicketStatus.REJECTED);
        assertThat(tickets.get(0).getDmFeedback()).isEqualTo(SYSTEM_FEEDBACK);
        assertThat(reload(a1).getCampaignId()).isNull();
    }

    @Test
    @DisplayName("Detach preview: DM lists every character sorted by name, with owner ids")
    void previewForDmListsAll() throws Exception {
        enroll(playerA);
        enroll(playerB);
        newCharacter(playerB, "beta");
        newCharacter(playerA, "Zeta");
        newCharacter(dm, "Alfa");

        mockMvc.perform(get("/api/campaigns/" + campaignId + "/detach-preview")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].name").value("Alfa"))
                .andExpect(jsonPath("$[0].ownerId").value(dm.getId().toString()))
                .andExpect(jsonPath("$[0].characterId").exists())
                .andExpect(jsonPath("$[1].name").value("beta"))
                .andExpect(jsonPath("$[2].name").value("Zeta"));
    }

    @Test
    @DisplayName("Detach preview: filters by userId; members see only their own; others are 403")
    void previewByUser() throws Exception {
        enroll(playerA);
        enroll(playerB);
        newCharacter(playerA, "Alfa");
        newCharacter(playerB, "Beta");

        mockMvc.perform(get("/api/campaigns/" + campaignId + "/detach-preview")
                        .param("userId", playerA.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Alfa"));

        mockMvc.perform(get("/api/campaigns/" + campaignId + "/detach-preview")
                        .param("userId", playerA.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].ownerId").value(playerA.getId().toString()));

        mockMvc.perform(get("/api/campaigns/" + campaignId + "/detach-preview")
                        .param("userId", playerB.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/campaigns/" + campaignId + "/detach-preview")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/campaigns/" + campaignId + "/detach-preview")
                        .param("userId", outsider.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, outsiderToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/campaigns/" + UUID.randomUUID() + "/detach-preview")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound());
    }
}
