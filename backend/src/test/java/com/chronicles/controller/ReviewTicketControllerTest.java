package com.chronicles.controller;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignPlayer;
import com.chronicles.domain.CampaignPlayerId;
import com.chronicles.domain.Character;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.AttributeRow;
import com.chronicles.domain.jsonb.CharacterAttributes;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.campaign.CampaignRequest;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.dto.review.ReviewDecisionRequest;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class ReviewTicketControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CharacterRepository characterRepository;
    @Autowired private CampaignRepository campaignRepository;
    @Autowired private CampaignPlayerRepository campaignPlayerRepository;
    @Autowired private JwtService jwtService;

    private User dmUser;
    private String dmToken;
    private User playerUser;
    private String playerToken;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        dmUser = userRepository.save(User.builder()
                .username("dm_" + unique).email("dm_" + unique + "@chronicles.com")
                .passwordHash("hashed").role(Role.ROLE_USER).isActive(true).build());
        dmToken = "Bearer " + jwtService.generateToken(dmUser);

        playerUser = userRepository.save(User.builder()
                .username("pl_" + unique).email("pl_" + unique + "@chronicles.com")
                .passwordHash("hashed").role(Role.ROLE_USER).isActive(true).build());
        playerToken = "Bearer " + jwtService.generateToken(playerUser);
    }

    private String createCampaign() throws Exception {
        CampaignRequest req = CampaignRequest.builder().name("Arton").subtitulo("s").universo("u").build();
        String body = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String campaignId = objectMapper.readTree(body).get("id").asText();

        // D-25: only DM / enrolled players can link characters to a campaign
        Campaign campaign = campaignRepository.findById(UUID.fromString(campaignId)).orElseThrow();
        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(campaign.getId(), playerUser.getId()))
                .campaign(campaign)
                .user(playerUser)
                .build());
        return campaignId;
    }

    private CharacterSheet sheetWithForce(int value) {
        return CharacterSheet.builder()
                .attributes(CharacterAttributes.builder()
                        .forAttr(AttributeRow.builder().natural(value).build())
                        .build())
                .build();
    }

    @Test
    @DisplayName("Review tickets: submit creates PENDING ticket, DM approval closes it with feedback")
    void shouldCreateAndApproveTicket() throws Exception {
        String campaignId = createCampaign();
        Character character = characterRepository.save(Character.builder()
                .user(playerUser).campaignId(UUID.fromString(campaignId)).name("Kaelen")
                .currentLevel(1).xp(0).sheet(sheetWithForce(12)).build());

        CharacterRequest submit = CharacterRequest.builder()
                .name("Kaelen").campaignId(UUID.fromString(campaignId))
                .attributes(CharacterAttributes.builder()
                        .forAttr(AttributeRow.builder().natural(14).build()).build())
                .build();

        mockMvc.perform(post("/api/characters/" + character.getId() + "/submit-review")
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submit)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/users/me/review-tickets").header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].characterName").value("Kaelen"))
                .andExpect(jsonPath("$[0].changes.portraitUrl").doesNotExist())
                .andExpect(jsonPath("$[0].changes.attributes.for.natural.last").value(12))
                .andExpect(jsonPath("$[0].changes.attributes.for.natural.new").value(14));

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/approve-character/" + character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReviewDecisionRequest("Bom trabalho"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/campaigns/" + campaignId + "/review-tickets").header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status").value("APPROVED"))
                .andExpect(jsonPath("$[0].dmFeedback").value("Bom trabalho"))
                .andExpect(jsonPath("$[0].reviewerId").value(dmUser.getId().toString()))
                .andExpect(jsonPath("$[0].reviewedAt").exists())
                .andExpect(jsonPath("$[0].playerName").value(playerUser.getUsername()));
    }

    @Test
    @DisplayName("Review tickets: rejection without body still works; resubmission reuses pending ticket")
    void shouldRejectWithoutBodyAndNotDuplicatePending() throws Exception {
        String campaignId = createCampaign();
        Character character = characterRepository.save(Character.builder()
                .user(playerUser).campaignId(UUID.fromString(campaignId)).name("Kaelen")
                .currentLevel(1).xp(0).sheet(sheetWithForce(12)).build());

        for (int value : new int[]{14, 15}) {
            CharacterRequest submit = CharacterRequest.builder()
                    .name("Kaelen").campaignId(UUID.fromString(campaignId))
                    .attributes(CharacterAttributes.builder()
                            .forAttr(AttributeRow.builder().natural(value).build()).build())
                    .build();
            mockMvc.perform(post("/api/characters/" + character.getId() + "/submit-review")
                            .header(HttpHeaders.AUTHORIZATION, playerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(submit)))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/users/me/review-tickets").header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].changes.attributes.for.natural.new").value(15));

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/reject-character/" + character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/users/me/review-tickets").header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(jsonPath("$[0].status").value("REJECTED"));
    }

    @Test
    @DisplayName("Review tickets: only the campaign DM can list campaign tickets")
    void shouldForbidNonDmFromCampaignTickets() throws Exception {
        String campaignId = createCampaign();
        mockMvc.perform(get("/api/campaigns/" + campaignId + "/review-tickets")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Review tickets: deleting the campaign detaches the character, clears the pending review and rejects the ticket")
    void shouldCleanPendingReviewWhenCampaignIsDeleted() throws Exception {
        String campaignId = createCampaign();
        Character character = characterRepository.save(Character.builder()
                .user(playerUser).campaignId(UUID.fromString(campaignId)).name("Kaelen")
                .currentLevel(1).xp(0).sheet(sheetWithForce(12)).build());

        CharacterRequest submit = CharacterRequest.builder()
                .name("Kaelen").campaignId(UUID.fromString(campaignId))
                .attributes(CharacterAttributes.builder()
                        .forAttr(AttributeRow.builder().natural(14).build()).build())
                .build();
        mockMvc.perform(post("/api/characters/" + character.getId() + "/submit-review")
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submit)))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/campaigns/" + campaignId).header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getCampaignId()).isNull();
        assertThat(reloaded.getIsPendingReview()).isFalse();
        assertThat(reloaded.getProposedSheet()).isNull();

        mockMvc.perform(get("/api/users/me/review-tickets").header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status").value("REJECTED"));
    }

    @Test
    @DisplayName("FR-IMG-12: submit-review com qualquer portraitUrl nunca gera entrada portraitUrl em changes e não afeta a coluna")
    void shouldNeverIncludePortraitUrlInReviewChanges() throws Exception {
        String campaignId = createCampaign();
        Character character = characterRepository.save(Character.builder()
                .user(playerUser).campaignId(UUID.fromString(campaignId)).name("Kaelen")
                .currentLevel(1).xp(0).portraitUrl("original-key.png")
                .sheet(sheetWithForce(12)).build());

        for (String portraitVal : List.of("https://x.example/a.png", "data:image/png;base64,abc", "some-other-key.png", "   ", "")) {
            CharacterRequest submit = CharacterRequest.builder()
                    .name("Kaelen").campaignId(UUID.fromString(campaignId))
                    .portraitUrl(portraitVal)
                    .attributes(CharacterAttributes.builder()
                            .forAttr(AttributeRow.builder().natural(15).build()).build())
                    .build();

            mockMvc.perform(post("/api/characters/" + character.getId() + "/submit-review")
                            .header(HttpHeaders.AUTHORIZATION, playerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(submit)))
                    .andExpect(status().isOk());

            mockMvc.perform(get("/api/users/me/review-tickets").header(HttpHeaders.AUTHORIZATION, playerToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].changes.portraitUrl").doesNotExist());

            Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
            assertThat(reloaded.getPortraitUrl()).isEqualTo("original-key.png");
        }
    }

    @Test
    @DisplayName("GET /api/campaigns/{id}/review-tickets/pending-count retorna contagem precisa, 403 para jogador e 200 para admin")
    void pendingReviewCountReturnsAccurateCountAndEnforcesPermissions() throws Exception {
        String campaignId1 = createCampaign();
        UUID camp1 = UUID.fromString(campaignId1);

        String campaignId2 = createCampaign();
        UUID camp2 = UUID.fromString(campaignId2);

        Character char1 = characterRepository.save(Character.builder()
                .user(playerUser).campaignId(camp1).name("Char 1")
                .currentLevel(1).xp(0).sheet(sheetWithForce(10)).build());
        CharacterRequest req1 = CharacterRequest.builder().name("Char 1").campaignId(camp1)
                .attributes(CharacterAttributes.builder().forAttr(AttributeRow.builder().natural(12).build()).build())
                .build();
        mockMvc.perform(post("/api/characters/" + char1.getId() + "/submit-review")
                .header(HttpHeaders.AUTHORIZATION, playerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req1)))
                .andExpect(status().isOk());

        Character char2 = characterRepository.save(Character.builder()
                .user(playerUser).campaignId(camp1).name("Char 2")
                .currentLevel(1).xp(0).sheet(sheetWithForce(10)).build());
        CharacterRequest req2 = CharacterRequest.builder().name("Char 2").campaignId(camp1)
                .attributes(CharacterAttributes.builder().forAttr(AttributeRow.builder().natural(14).build()).build())
                .build();
        mockMvc.perform(post("/api/characters/" + char2.getId() + "/submit-review")
                .header(HttpHeaders.AUTHORIZATION, playerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req2)))
                .andExpect(status().isOk());

        Character char3 = characterRepository.save(Character.builder()
                .user(playerUser).campaignId(camp2).name("Char 3")
                .currentLevel(1).xp(0).sheet(sheetWithForce(10)).build());
        CharacterRequest req3 = CharacterRequest.builder().name("Char 3").campaignId(camp2)
                .attributes(CharacterAttributes.builder().forAttr(AttributeRow.builder().natural(16).build()).build())
                .build();
        mockMvc.perform(post("/api/characters/" + char3.getId() + "/submit-review")
                .header(HttpHeaders.AUTHORIZATION, playerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req3)))
                .andExpect(status().isOk());

        // 1. DM consulta campanha 1 -> count: 2
        mockMvc.perform(get("/api/campaigns/{id}/review-tickets/pending-count", camp1)
                .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));

        // 2. DM aprova o ticket do char1
        mockMvc.perform(post("/api/campaigns/{id}/approve-character/{charId}", camp1, char1.getId())
                .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk());

        // Agora a contagem deve ser 1
        mockMvc.perform(get("/api/campaigns/{id}/review-tickets/pending-count", camp1)
                .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));

        // 3. Admin (ROLE_ADMIN, não é DM) consulta campanha 1 -> 200 {"count": 1}
        User adminUser = userRepository.save(User.builder()
                .username("admin_" + UUID.randomUUID().toString().substring(0, 6))
                .email("admin_" + UUID.randomUUID().toString().substring(0, 6) + "@chronicles.com")
                .passwordHash("hashed").role(Role.ROLE_ADMIN).isActive(true).build());
        String adminToken = "Bearer " + jwtService.generateToken(adminUser);

        mockMvc.perform(get("/api/campaigns/{id}/review-tickets/pending-count", camp1)
                .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));

        // 4. Jogador consulta campanha 1 -> 403 Forbidden
        mockMvc.perform(get("/api/campaigns/{id}/review-tickets/pending-count", camp1)
                .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isForbidden());

        // 5. Campanha inexistente -> 404 Not Found
        mockMvc.perform(get("/api/campaigns/{id}/review-tickets/pending-count", UUID.randomUUID())
                .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound());
    }
}
