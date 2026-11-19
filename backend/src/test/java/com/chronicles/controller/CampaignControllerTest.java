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
import com.chronicles.dto.campaign.AddPlayerRequest;
import com.chronicles.dto.campaign.CampaignRequest;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.dto.invite.InviteSentResponse;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CampaignControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CharacterRepository characterRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private CampaignPlayerRepository campaignPlayerRepository;

    @Autowired
    private EntityManager entityManager;

    @org.springframework.boot.test.mock.mockito.MockBean
    private com.chronicles.service.FileStorageService fileStorageService;

    private User dmUser;
    private String dmToken;

    private User playerUser;
    private String playerToken;

    @BeforeEach
    void setUp() {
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
    }

    @Test
    @DisplayName("Campaign & DM Review: should create campaign, join via invite code, and approve character evolution")
    void shouldExecuteFullCampaignAndDMReviewWorkflow() throws Exception {
        // 1. DM creates campaign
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
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.name").value("Crônicas de Arton"))
                .andExpect(jsonPath("$.inviteCode").exists())
                .andExpect(jsonPath("$.isDm").value(true))
                .andReturn();

        String campaignId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .get("id").asText();
        String inviteCode = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .get("inviteCode").asText();

        // 2. Player joins campaign via invite code
        AddPlayerRequest joinRequest = AddPlayerRequest.builder()
                .inviteCode(inviteCode)
                .build();

        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(joinRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.players", hasSize(1)));

        // 3. Player creates a character in the campaign with pending review
        CharacterSheet baseSheet = CharacterSheet.builder()
                .attributes(CharacterAttributes.builder()
                        .con(AttributeRow.builder().natural(12).build())
                        .forAttr(AttributeRow.builder().natural(14).build())
                        .build())
                .build();

        CharacterSheet proposedSheet = CharacterSheet.builder()
                .attributes(CharacterAttributes.builder()
                        .con(AttributeRow.builder().natural(13).build())
                        .forAttr(AttributeRow.builder().natural(16).build())
                        .build())
                .build();

        Character character = characterRepository.save(Character.builder()
                .user(playerUser)
                .campaignId(UUID.fromString(campaignId))
                .name("Kaelen")
                .currentLevel(1)
                .xp(1000)
                .isPendingReview(true)
                .sheet(baseSheet)
                .proposedSheet(proposedSheet)
                .build());

        // 4. DM approves the character's proposed evolution
        mockMvc.perform(post("/api/campaigns/" + campaignId + "/approve-character/" + character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPendingDMReview").value(false))
                .andExpect(jsonPath("$.attributes.for.natural").value(16))
                .andExpect(jsonPath("$.attributes.con.natural").value(13));

        // 5. Submit another proposed change and test rejection
        character = characterRepository.findById(character.getId()).orElseThrow();
        character.setIsPendingReview(true);
        character.setProposedSheet(CharacterSheet.builder()
                .attributes(CharacterAttributes.builder()
                        .con(AttributeRow.builder().natural(18).build())
                        .build())
                .build());
        characterRepository.save(character);

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/reject-character/" + character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPendingDMReview").value(false))
                .andExpect(jsonPath("$.attributes.con.natural").value(13));

        // 6. Verify DM CANNOT approve their own character
        Character dmOwnChar = characterRepository.save(Character.builder()
                .user(dmUser)
                .campaignId(UUID.fromString(campaignId))
                .name("DM Self Char")
                .currentLevel(1)
                .xp(1000)
                .isPendingReview(true)
                .sheet(baseSheet)
                .proposedSheet(proposedSheet)
                .build());

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/approve-character/" + dmOwnChar.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isForbidden());

        // 7. DM levels up player character via campaign endpoint
        mockMvc.perform(post("/api/campaigns/" + campaignId + "/characters/" + character.getId() + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value(2));
    }

    @Test
    @DisplayName("Campaign membership: e-mail invite enrolls only after accept; players never see e-mails; legacy POST /players is gone")
    void shouldInviteByEmailAcceptAndJoinByCodeWithoutLeakingEmails() throws Exception {
        // 1. DM creates campaign
        CampaignRequest createRequest = CampaignRequest.builder()
                .name("Guerra Táurica")
                .subtitulo("A marcha do general")
                .universo("Medieval")
                .build();

        MvcResult createResult = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andReturn();

        String campaignId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .get("id").asText();
        String inviteCode = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .get("inviteCode").asText();

        // 2. DM invites player by e-mail: uniform answer, nobody is enrolled yet
        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InviteRequest.builder().email(playerUser.getEmail()).build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(InviteSentResponse.UNIFORM_MESSAGE));

        mockMvc.perform(get("/api/campaigns/" + campaignId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.players", hasSize(0)));

        // 3. invitee accepts, then the DM sees the player with e-mail
        MvcResult listResult = mockMvc.perform(get("/api/invites")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andReturn();
        String inviteId = objectMapper.readTree(listResult.getResponse().getContentAsString()).get(0).get("id").asText();

        mockMvc.perform(post("/api/invites/" + inviteId + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/campaigns/" + campaignId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dmName").value(dmUser.getDisplayName()))
                .andExpect(jsonPath("$.players", hasSize(1)))
                .andExpect(jsonPath("$.players[0].userId").value(playerUser.getId().toString()))
                .andExpect(jsonPath("$.players[0].name").value(playerUser.getDisplayName()))
                .andExpect(jsonPath("$.players[0].email").value(playerUser.getEmail()));

        // 4. Create another player and test joining via /api/campaigns/join with inviteCode
        String unique = UUID.randomUUID().toString().substring(0, 8);
        User player2 = userRepository.save(User.builder()
                .username("player2_" + unique)
                .email("player2_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        String player2Token = "Bearer " + jwtService.generateToken(player2);

        AddPlayerRequest joinRequest = AddPlayerRequest.builder()
                .inviteCode(inviteCode)
                .build();

        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, player2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(joinRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(campaignId))
                .andExpect(jsonPath("$.players[*].userId", hasItem(player2.getId().toString())))
                .andExpect(jsonPath("$.inviteCode").doesNotExist());

        // 5. a player viewer receives names only: no e-mail key, no DM e-mail (FR-INV-11)
        MvcResult playerView = mockMvc.perform(get("/api/campaigns/" + campaignId)
                        .header(HttpHeaders.AUTHORIZATION, player2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dmName").value(dmUser.getDisplayName()))
                .andExpect(jsonPath("$.players", hasSize(2)))
                .andExpect(jsonPath("$.players[0].userId").value(playerUser.getId().toString()))
                .andExpect(jsonPath("$.players[1].userId").value(player2.getId().toString()))
                .andExpect(jsonPath("$.players[0].email").doesNotExist())
                .andExpect(jsonPath("$.players[1].email").doesNotExist())
                .andExpect(jsonPath("$.dmEmail").doesNotExist())
                .andExpect(jsonPath("$.inviteCode").doesNotExist())
                .andReturn();
        String playerBody = playerView.getResponse().getContentAsString();
        assertThat(playerBody).doesNotContain(dmUser.getEmail());
        assertThat(playerBody).doesNotContain(playerUser.getEmail());
        assertThat(playerBody).doesNotContain(player2.getEmail());

        // the list endpoint behaves the same for players
        MvcResult playerList = mockMvc.perform(get("/api/campaigns").param("role", "player")
                        .header(HttpHeaders.AUTHORIZATION, player2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].players[0].email").doesNotExist())
                .andReturn();
        assertThat(playerList.getResponse().getContentAsString()).doesNotContain("@chronicles.com");

        // 6. invalid code on /join answers 404
        AddPlayerRequest invalidRequest = AddPlayerRequest.builder()
                .inviteCode("INVALID99")
                .build();

        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, player2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isNotFound());

        // 7. the legacy direct-add route is gone in both branches (FR-INV-06) and creates no row
        User outsider = userRepository.save(User.builder()
                .username("outsider_" + unique)
                .email("outsider_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        String outsiderToken = "Bearer " + jwtService.generateToken(outsider);
        long before = campaignPlayerRepository.count();

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/players")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + outsider.getEmail() + "\"}"))
                .andExpect(result -> assertThat(org.springframework.http.HttpStatus.valueOf(result.getResponse().getStatus()).is2xxSuccessful()).isFalse());

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/players")
                        .header(HttpHeaders.AUTHORIZATION, outsiderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(AddPlayerRequest.builder().inviteCode(inviteCode).build())))
                .andExpect(result -> assertThat(org.springframework.http.HttpStatus.valueOf(result.getResponse().getStatus()).is2xxSuccessful()).isFalse());

        assertThat(campaignPlayerRepository.count()).isEqualTo(before);
        assertThat(campaignPlayerRepository.existsByCampaignIdAndUserId(UUID.fromString(campaignId), outsider.getId())).isFalse();
    }

    @Test
    @DisplayName("FR-INV-11 adjacency: DM of A and player of B sees e-mails in A only; campaign without players answers []")
    void shouldExposeEmailsOnlyInCampaignsWhereViewerIsDm() throws Exception {
        MvcResult aResult = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                CampaignRequest.builder().name("Mesa A").subtitulo("s").universo("u").build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.players").isArray())
                .andExpect(jsonPath("$.players", hasSize(0)))
                .andReturn();
        String campAId = objectMapper.readTree(aResult.getResponse().getContentAsString()).get("id").asText();
        String campACode = objectMapper.readTree(aResult.getResponse().getContentAsString()).get("inviteCode").asText();

        MvcResult bResult = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                CampaignRequest.builder().name("Mesa B").subtitulo("s").universo("u").build())))
                .andExpect(status().isCreated())
                .andReturn();
        String campBId = objectMapper.readTree(bResult.getResponse().getContentAsString()).get("id").asText();
        String campBCode = objectMapper.readTree(bResult.getResponse().getContentAsString()).get("inviteCode").asText();

        // dmUser joins B as player; playerUser joins A as player
        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(AddPlayerRequest.builder().inviteCode(campBCode).build())))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(AddPlayerRequest.builder().inviteCode(campACode).build())))
                .andExpect(status().isOk());

        // as DM of A: sees the e-mail of A's player
        mockMvc.perform(get("/api/campaigns/" + campAId).header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.players[0].email").value(playerUser.getEmail()));

        // as player of B: the only player in B is dmUser itself, and no e-mail is sent
        MvcResult asPlayer = mockMvc.perform(get("/api/campaigns/" + campBId).header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isDm").value(false))
                .andExpect(jsonPath("$.players[0].userId").value(dmUser.getId().toString()))
                .andExpect(jsonPath("$.players[0].email").doesNotExist())
                .andExpect(jsonPath("$.dmName").value(playerUser.getDisplayName()))
                .andReturn();
        assertThat(asPlayer.getResponse().getContentAsString()).doesNotContain(playerUser.getEmail());
        assertThat(asPlayer.getResponse().getContentAsString()).doesNotContain(dmUser.getEmail());

        // listing without role mixes both, e-mails only on the campaign where dmUser is the DM
        mockMvc.perform(get("/api/campaigns").header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + campAId + "')].players[0].email").value(playerUser.getEmail()))
                .andExpect(jsonPath("$[?(@.id=='" + campBId + "')].players[0].email").isEmpty());
    }

    @Test
    @DisplayName("FR-INV-11 ordering: players come ordered by joinedAt ascending, admin sees e-mails")
    void shouldOrderPlayersByJoinedAtAndShowEmailsToAdmin() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                CampaignRequest.builder().name("Mesa Ordem").subtitulo("s").universo("u").build())))
                .andExpect(status().isCreated())
                .andReturn();
        String campaignId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();
        Campaign campaign = campaignRepository.findById(UUID.fromString(campaignId)).orElseThrow();

        String unique = UUID.randomUUID().toString().substring(0, 8);
        User early = userRepository.save(User.builder().username("early_" + unique)
                .email("early_" + unique + "@chronicles.com").passwordHash("hashed")
                .role(Role.ROLE_USER).isActive(true).build());
        User late = userRepository.save(User.builder().username("late_" + unique)
                .email("late_" + unique + "@chronicles.com").passwordHash("hashed")
                .role(Role.ROLE_USER).isActive(true).build());
        User admin = userRepository.save(User.builder().username("adm_" + unique)
                .email("adm_" + unique + "@chronicles.com").passwordHash("hashed")
                .role(Role.ROLE_ADMIN).isActive(true).build());

        // insert "late" first, but with a later joined_at than "early"
        for (User u : new User[]{late, early}) {
            campaignPlayerRepository.saveAndFlush(CampaignPlayer.builder()
                    .id(new CampaignPlayerId(campaign.getId(), u.getId()))
                    .campaign(campaign).user(u).build());
        }
        entityManager.createNativeQuery("UPDATE campaign_players SET joined_at = :t WHERE campaign_id = :c AND user_id = :u")
                .setParameter("t", java.time.Instant.parse("2026-01-02T00:00:00Z"))
                .setParameter("c", campaign.getId()).setParameter("u", late.getId()).executeUpdate();
        entityManager.createNativeQuery("UPDATE campaign_players SET joined_at = :t WHERE campaign_id = :c AND user_id = :u")
                .setParameter("t", java.time.Instant.parse("2026-01-01T00:00:00Z"))
                .setParameter("c", campaign.getId()).setParameter("u", early.getId()).executeUpdate();
        entityManager.clear();

        mockMvc.perform(get("/api/campaigns/" + campaignId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.generateToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.players", hasSize(2)))
                .andExpect(jsonPath("$.players[0].userId").value(early.getId().toString()))
                .andExpect(jsonPath("$.players[1].userId").value(late.getId().toString()))
                .andExpect(jsonPath("$.players[0].email").value(early.getEmail()))
                .andExpect(jsonPath("$.players[1].email").value(late.getEmail()));
    }

    @Test
    @DisplayName("Campaign filtering by role: should separate master campaigns from player campaigns")
    void shouldFilterCampaignsByRole() throws Exception {
        // 1. dmUser creates Campaign A (where dmUser is DM)
        CampaignRequest campARequest = CampaignRequest.builder()
                .name("Campanha do Mestre A")
                .subtitulo("Mestrada por dmUser")
                .universo("Medieval")
                .build();

        MvcResult campAResult = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(campARequest)))
                .andExpect(status().isCreated())
                .andReturn();
        String campAId = objectMapper.readTree(campAResult.getResponse().getContentAsString()).get("id").asText();

        // 2. playerUser creates Campaign B (where playerUser is DM)
        CampaignRequest campBRequest = CampaignRequest.builder()
                .name("Campanha do Mestre B")
                .subtitulo("Mestrada por playerUser")
                .universo("Cyberpunk")
                .build();

        MvcResult campBResult = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(campBRequest)))
                .andExpect(status().isCreated())
                .andReturn();
        String campBId = objectMapper.readTree(campBResult.getResponse().getContentAsString()).get("id").asText();
        String campBCode = objectMapper.readTree(campBResult.getResponse().getContentAsString()).get("inviteCode").asText();

        // 3. dmUser joins Campaign B as a Player
        AddPlayerRequest joinRequest = AddPlayerRequest.builder()
                .inviteCode(campBCode)
                .build();

        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(joinRequest)))
                .andExpect(status().isOk());

        // 4. dmUser queries with role=dm: must only see Campanha A, NOT Campanha B
        mockMvc.perform(get("/api/campaigns")
                        .param("role", "dm")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(campAId));

        // 5. dmUser queries with role=player: must only see Campanha B, NOT Campanha A
        mockMvc.perform(get("/api/campaigns")
                        .param("role", "player")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(campBId));

        // 6. dmUser queries without role: sees both campaigns
        mockMvc.perform(get("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    private byte[] createValidPngBytes() throws Exception {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(10, 10, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setColor(java.awt.Color.CYAN);
        g.fillRect(0, 0, 10, 10);
        g.dispose();

        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    @Test
    @DisplayName("PATCH /api/campaigns/{id}/lore deve atualizar a história da campanha com sucesso pelo DM")
    void shouldUpdateCampaignLoreSuccessfully() throws Exception {
        CampaignRequest createRequest = CampaignRequest.builder()
                .name("Campanha Lore Teste")
                .subtitulo("Subtítulo")
                .universo("Medieval")
                .lore("História inicial")
                .build();

        MvcResult createResult = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lore").value("História inicial"))
                .andReturn();

        String campaignId = objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

        byte[] bytes = createValidPngBytes();
        org.springframework.mock.web.MockMultipartFile file = new org.springframework.mock.web.MockMultipartFile("file", "banner.png", MediaType.IMAGE_PNG_VALUE, bytes);
        MvcResult uploadResult = mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .param("campaignId", campaignId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isCreated())
                .andReturn();
        String key = objectMapper.readTree(uploadResult.getResponse().getContentAsString()).get("key").asText();

        CampaignRequest updateRequest = CampaignRequest.builder()
                .name("Campanha Lore Teste")
                .subtitulo("Subtítulo")
                .universo("Medieval")
                .lore("História inicial")
                .ilustracao(key)
                .build();

        mockMvc.perform(put("/api/campaigns/" + campaignId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.illustrationKey").value(key))
                .andExpect(jsonPath("$.illustrationUrl").value(org.hamcrest.Matchers.endsWith(key)));

        java.util.Map<String, String> patchBody = java.util.Map.of("lore", "História atualizada e épica dos reinos ancestrais.");

        mockMvc.perform(patch("/api/campaigns/" + campaignId + "/lore")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchBody)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(campaignId))
                .andExpect(jsonPath("$.lore").value("História atualizada e épica dos reinos ancestrais."))
                .andExpect(jsonPath("$.illustrationKey").value(key))
                .andExpect(jsonPath("$.illustrationUrl").value(org.hamcrest.Matchers.endsWith(key)));

        // Player cannot patch lore
        mockMvc.perform(patch("/api/campaigns/" + campaignId + "/lore")
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchBody)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Campaign limit: a regular DM cannot create more than 5 campaigns, an admin is exempt")
    void shouldLimitCampaignsPerDmExceptAdmin() throws Exception {
        CampaignRequest request = CampaignRequest.builder().name("Mesa").subtitulo("s").universo("u").build();
        String body = objectMapper.writeValueAsString(request);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/campaigns")
                            .header(HttpHeaders.AUTHORIZATION, dmToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Limite de 5 campanhas")));

        String unique = UUID.randomUUID().toString().substring(0, 8);
        User admin = userRepository.save(User.builder()
                .username("admin_" + unique)
                .email("admin_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_ADMIN)
                .isActive(true)
                .build());
        String adminToken = "Bearer " + jwtService.generateToken(admin);

        for (int i = 0; i < 6; i++) {
            mockMvc.perform(post("/api/campaigns")
                            .header(HttpHeaders.AUTHORIZATION, adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated());
        }
    }

    @Test
    @DisplayName("Client errors stay 4xx: malformed UUID in the path and a missing /join body answer 400, not 500")
    void shouldAnswer400ForMalformedUuidAndMissingBody() throws Exception {
        mockMvc.perform(get("/api/campaigns/not-a-uuid/invites")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, playerToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }
}
