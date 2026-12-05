package com.chronicles.controller;

import com.chronicles.domain.*;
import com.chronicles.dto.CampaignLoreCreateDTO;
import com.chronicles.dto.CampaignNpcCreateDTO;
import com.chronicles.repository.*;
import com.chronicles.security.JwtService;
import com.chronicles.service.FileStorageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class NpcLoreImageTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private FileStorageService fileStorageService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private CampaignNpcRepository campaignNpcRepository;

    @Autowired
    private CampaignLoreRepository campaignLoreRepository;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User dmUser;
    private String dmToken;

    private User playerUser;
    private String playerToken;

    private User otherDmUser;
    private String otherDmToken;

    private User adminUser;
    private String adminToken;

    private Campaign campaign;
    private Campaign otherCampaign;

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

        otherDmUser = userRepository.save(User.builder()
                .username("otherdm_" + unique)
                .email("otherdm_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        otherDmToken = "Bearer " + jwtService.generateToken(otherDmUser);

        adminUser = userRepository.save(User.builder()
                .username("admin_" + unique)
                .email("admin_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_ADMIN)
                .isActive(true)
                .build());
        adminToken = "Bearer " + jwtService.generateToken(adminUser);

        campaign = campaignRepository.save(Campaign.builder()
                .name("Campanha Principal " + unique)
                .dm(dmUser)
                .inviteCode("INV1-" + unique)
                .build());

        otherCampaign = campaignRepository.save(Campaign.builder()
                .name("Outra Campanha " + unique)
                .dm(otherDmUser)
                .inviteCode("INV2-" + unique)
                .build());

        jdbcTemplate.update(
                "INSERT INTO campaign_players (campaign_id, user_id, joined_at) VALUES (?, ?, NOW())",
                campaign.getId(),
                playerUser.getId()
        );
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM campaign_lore WHERE campaign_id IN (?, ?)",
                campaign.getId(), otherCampaign.getId());
        jdbcTemplate.update("DELETE FROM campaign_npcs WHERE campaign_id IN (?, ?)",
                campaign.getId(), otherCampaign.getId());
        jdbcTemplate.update("DELETE FROM campaign_players WHERE campaign_id IN (?, ?)",
                campaign.getId(), otherCampaign.getId());
        jdbcTemplate.update("DELETE FROM campaigns WHERE id IN (?, ?)",
                campaign.getId(), otherCampaign.getId());
        jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id IN (?, ?, ?, ?)",
                dmUser.getId(), playerUser.getId(), otherDmUser.getId(), adminUser.getId());
        jdbcTemplate.update("DELETE FROM media_upload_attempts WHERE user_id IN (?, ?, ?, ?)",
                dmUser.getId(), playerUser.getId(), otherDmUser.getId(), adminUser.getId());
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)",
                dmUser.getId(), playerUser.getId(), otherDmUser.getId(), adminUser.getId());
    }

    private byte[] createValidPngBytes() throws Exception {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.CYAN);
        g.fillRect(0, 0, 10, 10);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    private String uploadImageAs(String token, UUID campaignId) throws Exception {
        byte[] bytes = createValidPngBytes();
        MockMultipartFile file = new MockMultipartFile("file", "test.png", MediaType.IMAGE_PNG_VALUE, bytes);

        MockMultipartHttpServletRequestBuilder builder = multipart("/api/uploads/images");
        builder.file(file).header(HttpHeaders.AUTHORIZATION, token);
        if (campaignId != null) {
            builder.param("campaignId", campaignId.toString());
        }

        MvcResult result = mockMvc.perform(builder)
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.get("key").asText();
    }

    // ==========================================
    // TASK 1: NPC Image Tests
    // ==========================================

    @Test
    @DisplayName("NPC: POST com chave PENDING da campanha confirma asset e retorna portraitKey e portraitUrl")
    void shouldCreateNpcWithValidCampaignKey() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignNpcCreateDTO request = CampaignNpcCreateDTO.builder()
                .name("Eldrin")
                .portraitUrl(key)
                .build();

        mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.portraitKey").value(key))
                .andExpect(jsonPath("$.portraitUrl").value(org.hamcrest.Matchers.endsWith("/" + key)));

        MediaAsset asset = mediaAssetRepository.findByStorageKey(key).orElseThrow();
        assertThat(asset.getStatus()).isEqualTo(MediaAssetStatus.CONFIRMED);
    }

    @Test
    @DisplayName("NPC: POST rejeita data URL, URL externa, chave pessoal, chave de outra campanha ou confirmada")
    void shouldRejectInvalidNpcPortraits() throws Exception {
        // Data URL -> 400 errors.portraitUrl
        mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("N1").portraitUrl("data:image/png;base64,abc").build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.portraitUrl").exists());

        // External URL -> 400 errors.portraitUrl
        mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("N2").portraitUrl("https://example.com/a.png").build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.portraitUrl").exists());

        // Personal key -> 400 detail
        String personalKey = uploadImageAs(dmToken, null);
        mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("N3").portraitUrl(personalKey).build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Imagem inválida ou já em uso. Envie a imagem novamente."));

        // Other campaign key -> 400 detail
        String otherCampaignKey = uploadImageAs(otherDmToken, otherCampaign.getId());
        mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("N4").portraitUrl(otherCampaignKey).build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Imagem inválida ou já em uso. Envie a imagem novamente."));

        // Already confirmed key -> 400 detail
        String confirmedKey = uploadImageAs(dmToken, campaign.getId());
        mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("N5").portraitUrl(confirmedKey).build())))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("N6").portraitUrl(confirmedKey).build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Imagem inválida ou já em uso. Envie a imagem novamente."));
    }

    @Test
    @DisplayName("NPC: PUT com a mesma chave preserva asset; PUT com nova chave apaga a antiga; PUT com null limpa")
    void shouldHandleNpcPortraitUpdatesAndQuota() throws Exception {
        String key1 = uploadImageAs(dmToken, campaign.getId());

        MvcResult createRes = mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("Thor").portraitUrl(key1).build())))
                .andExpect(status().isCreated())
                .andReturn();
        UUID npcId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText());

        // PUT with same key -> keeps asset
        mockMvc.perform(put("/api/campaigns/{id}/npcs/{npcId}", campaign.getId(), npcId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("Thor Odinson").portraitUrl(key1).build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portraitKey").value(key1));
        assertThat(mediaAssetRepository.findByStorageKey(key1)).isPresent();
        verify(fileStorageService, never()).remove(key1);

        // PUT with new key -> deletes key1
        String key2 = uploadImageAs(dmToken, campaign.getId());
        mockMvc.perform(put("/api/campaigns/{id}/npcs/{npcId}", campaign.getId(), npcId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("Thor Odinson").portraitUrl(key2).build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portraitKey").value(key2));
        assertThat(mediaAssetRepository.findByStorageKey(key1)).isEmpty();
        verify(fileStorageService, times(1)).remove(key1);

        // PUT with null -> deletes key2 and frees campaign quota
        mockMvc.perform(put("/api/campaigns/{id}/npcs/{npcId}", campaign.getId(), npcId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("Thor Sem Foto").portraitUrl(null).build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portraitKey").doesNotExist());
        assertThat(mediaAssetRepository.findByStorageKey(key2)).isEmpty();
        verify(fileStorageService, times(1)).remove(key2);
        assertThat(mediaAssetRepository.sumCampaignBytes(campaign.getId())).isZero();
    }

    @Test
    @DisplayName("NPC: DELETE remove asset do DB, objeto do storage e libera cota")
    void shouldDeleteNpcAndFreeQuota() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());
        MvcResult createRes = mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("Npc Delete").portraitUrl(key).build())))
                .andExpect(status().isCreated())
                .andReturn();
        UUID npcId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText());

        mockMvc.perform(delete("/api/campaigns/{id}/npcs/{npcId}", campaign.getId(), npcId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        assertThat(campaignNpcRepository.findById(npcId)).isEmpty();
        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, times(1)).remove(key);
        assertThat(mediaAssetRepository.sumCampaignBytes(campaign.getId())).isZero();
    }

    @Test
    @DisplayName("NPC: Promover NPC com retrato a persona cria/atualiza entrada com image_url null (D-11)")
    void shouldPromoteNpcToPersonaWithNullImageUrl() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());
        MvcResult createRes = mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("Valerius").portraitUrl(key).build())))
                .andExpect(status().isCreated())
                .andReturn();
        UUID npcId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText());

        mockMvc.perform(post("/api/campaigns/{id}/npcs/{npcId}/promote", campaign.getId(), npcId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk());

        CampaignLore lore = campaignLoreRepository.findByCampaignId(campaign.getId()).stream()
                .filter(l -> "persona".equalsIgnoreCase(l.getCategory()))
                .findFirst()
                .orElseThrow();
        assertThat(lore.getImageUrl()).isNull();
    }

    @Test
    @DisplayName("NPC: Admin em campanha alheia removendo retrato gera log [MEDIA-AUDIT] ENTITY_IMAGE_REMOVE_ADMIN")
    void shouldLogMediaAuditWhenForeignAdminRemovesNpcImage(CapturedOutput output) throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());
        MvcResult createRes = mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("NPC Admin Test").portraitUrl(key).build())))
                .andExpect(status().isCreated())
                .andReturn();
        UUID npcId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText());

        // Admin updates NPC setting portraitUrl to null
        mockMvc.perform(put("/api/campaigns/{id}/npcs/{npcId}", campaign.getId(), npcId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("NPC Admin Test").portraitUrl(null).build())))
                .andExpect(status().isOk());

        String auditLine = output.getAll().lines()
                .filter(l -> l.contains("[MEDIA-AUDIT]") && l.contains("action=ENTITY_IMAGE_REMOVE_ADMIN") && l.contains("entity=npc"))
                .findFirst()
                .orElseThrow();

        assertThat(auditLine).contains("actorId=" + adminUser.getId())
                .contains("campaignId=" + campaign.getId())
                .contains("imageOwnerId=" + dmUser.getId())
                .contains("key=" + key);
        assertThat(auditLine).doesNotContain("@");
    }

    // ==========================================
    // TASK 2: Lore Image Tests
    // ==========================================

    @Test
    @DisplayName("Lore: POST com chave PENDING confirma asset; dados inválidos são rejeitados")
    void shouldCreateLoreWithValidCampaignKeyAndRejectInvalid() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignLoreCreateDTO req = CampaignLoreCreateDTO.builder()
                .category("geografia")
                .title("Montanhas Uivantes")
                .imageUrl(key)
                .build();

        mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageKey").value(key))
                .andExpect(jsonPath("$.imageUrl").value(org.hamcrest.Matchers.endsWith("/" + key)));

        MediaAsset asset = mediaAssetRepository.findByStorageKey(key).orElseThrow();
        assertThat(asset.getStatus()).isEqualTo(MediaAssetStatus.CONFIRMED);

        // Data URL -> 400 errors.imageUrl
        mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignLoreCreateDTO.builder().category("geografia").title("L1").imageUrl("data:image/png;base64,abc").build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.imageUrl").exists());

        // External URL -> 400 errors.imageUrl
        mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignLoreCreateDTO.builder().category("geografia").title("L2").imageUrl("https://example.com/map.jpg").build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.imageUrl").exists());

        // Personal key -> 400 detail
        String personalKey = uploadImageAs(dmToken, null);
        mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignLoreCreateDTO.builder().category("geografia").title("L3").imageUrl(personalKey).build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Imagem inválida ou já em uso. Envie a imagem novamente."));

        // Other campaign key -> 400 detail
        String otherCampaignKey = uploadImageAs(otherDmToken, otherCampaign.getId());
        mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignLoreCreateDTO.builder().category("geografia").title("L4").imageUrl(otherCampaignKey).build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Imagem inválida ou já em uso. Envie a imagem novamente."));
    }

    @Test
    @DisplayName("D-12: Chave confirmada de NPC não pode ser usada na Lore, e chave da Lore não pode ser usada no NPC")
    void shouldEnforceD12BetweenNpcAndLore() throws Exception {
        String npcKey = uploadImageAs(dmToken, campaign.getId());
        mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("NPC 1").portraitUrl(npcKey).build())))
                .andExpect(status().isCreated());

        // Try using npcKey in Lore -> 400 detail
        mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignLoreCreateDTO.builder().category("geografia").title("Lore Com Foto de NPC").imageUrl(npcKey).build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Imagem inválida ou já em uso. Envie a imagem novamente."));

        String loreKey = uploadImageAs(dmToken, campaign.getId());
        mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignLoreCreateDTO.builder().category("geografia").title("Floresta").imageUrl(loreKey).build())))
                .andExpect(status().isCreated());

        // Try using loreKey in NPC -> 400 detail
        mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("NPC Com Foto de Lore").portraitUrl(loreKey).build())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Imagem inválida ou já em uso. Envie a imagem novamente."));
    }

    @Test
    @DisplayName("D-11: Persona ligada (data.npcId) lê imagem do NPC com imageKey null, visível para Mestre e jogador")
    void shouldDeriveLinkedPersonaImageFromNpc() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());
        MvcResult npcRes = mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("Garrick").portraitUrl(key).build())))
                .andExpect(status().isCreated())
                .andReturn();
        UUID npcId = UUID.fromString(objectMapper.readTree(npcRes.getResponse().getContentAsString()).get("id").asText());

        // Create persona with data.npcId
        Map<String, Object> data = new HashMap<>();
        data.put("npcId", npcId.toString());
        CampaignLoreCreateDTO loreReq = CampaignLoreCreateDTO.builder()
                .category("persona")
                .title("Garrick Persona")
                .isVisible(true)
                .data(data)
                .build();

        MvcResult loreRes = mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loreReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageKey").doesNotExist())
                .andExpect(jsonPath("$.imageUrl").value(org.hamcrest.Matchers.endsWith("/" + key)))
                .andReturn();
        UUID loreId = UUID.fromString(objectMapper.readTree(loreRes.getResponse().getContentAsString()).get("id").asText());

        // GET by id (DM)
        mockMvc.perform(get("/api/campaigns/{id}/lore/{loreId}", campaign.getId(), loreId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageKey").doesNotExist())
                .andExpect(jsonPath("$.imageUrl").value(org.hamcrest.Matchers.endsWith("/" + key)));

        // GET by id (Player)
        mockMvc.perform(get("/api/campaigns/{id}/lore/{loreId}", campaign.getId(), loreId)
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageKey").doesNotExist())
                .andExpect(jsonPath("$.imageUrl").value(org.hamcrest.Matchers.endsWith("/" + key)));

        // GET list (Player)
        mockMvc.perform(get("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, playerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].imageKey").doesNotExist())
                .andExpect(jsonPath("$[0].imageUrl").value(org.hamcrest.Matchers.endsWith("/" + key)));
    }

    @Test
    @DisplayName("D-11/Pitfall 7: data.npcId apontando para NPC de outra campanha ou inválido devolve imageUrl nulo")
    void shouldReturnNullImageUrlWhenPersonaPointsToForeignOrInvalidNpc() throws Exception {
        String otherKey = uploadImageAs(otherDmToken, otherCampaign.getId());
        MvcResult otherNpcRes = mockMvc.perform(post("/api/campaigns/{id}/npcs", otherCampaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, otherDmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("Foreign Npc").portraitUrl(otherKey).build())))
                .andExpect(status().isCreated())
                .andReturn();
        UUID otherNpcId = UUID.fromString(objectMapper.readTree(otherNpcRes.getResponse().getContentAsString()).get("id").asText());

        // Persona in campaign pointing to NPC of otherCampaign
        CampaignLore lore1 = campaignLoreRepository.save(CampaignLore.builder()
                .campaign(campaign)
                .category("persona")
                .title("Foreign Persona")
                .isVisible(true)
                .data(Map.of("npcId", otherNpcId.toString()))
                .build());

        mockMvc.perform(get("/api/campaigns/{id}/lore/{loreId}", campaign.getId(), lore1.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").doesNotExist())
                .andExpect(jsonPath("$.imageKey").doesNotExist());

        // Persona with non-UUID string
        CampaignLore lore2 = campaignLoreRepository.save(CampaignLore.builder()
                .campaign(campaign)
                .category("persona")
                .title("Invalid UUID Persona")
                .isVisible(true)
                .data(Map.of("npcId", "not-a-uuid"))
                .build());

        mockMvc.perform(get("/api/campaigns/{id}/lore/{loreId}", campaign.getId(), lore2.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").doesNotExist())
                .andExpect(jsonPath("$.imageKey").doesNotExist());
    }

    @Test
    @DisplayName("D-11: POST persona com data.npcId e chave de imageUrl ignora a chave (fica PENDING) e grava image_url null")
    void shouldIgnoreIncomingImageUrlWhenNpcIdIsPresent() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignLoreCreateDTO req = CampaignLoreCreateDTO.builder()
                .category("persona")
                .title("Persona Ignora")
                .imageUrl(key)
                .data(Map.of("npcId", UUID.randomUUID().toString()))
                .build();

        MvcResult res = mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID loreId = UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());

        CampaignLore saved = campaignLoreRepository.findById(loreId).orElseThrow();
        assertThat(saved.getImageUrl()).isNull();

        MediaAsset asset = mediaAssetRepository.findByStorageKey(key).orElseThrow();
        assertThat(asset.getStatus()).isEqualTo(MediaAssetStatus.PENDING);
    }

    @Test
    @DisplayName("D-18: Persona criada direto no histórico sem data.npcId tem imagem própria confirmada com imageKey")
    void shouldSupportDirectHistoryPersonaWithOwnImage() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignLoreCreateDTO req = CampaignLoreCreateDTO.builder()
                .category("persona")
                .title("Persona Histórica Sem NPC")
                .imageUrl(key)
                .data(Map.of("role", "Imperador Antigo"))
                .build();

        mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageKey").value(key))
                .andExpect(jsonPath("$.imageUrl").value(org.hamcrest.Matchers.endsWith("/" + key)));

        MediaAsset asset = mediaAssetRepository.findByStorageKey(key).orElseThrow();
        assertThat(asset.getStatus()).isEqualTo(MediaAssetStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Persona: Vincular a NPC apaga imagem própria; cópia legada é limpa sem apagar asset do NPC; DELETE da persona não afeta NPC")
    void shouldHandlePersonaLinkingAndLegacyNpcKey() throws Exception {
        // 1. Create persona with own image (D-18)
        String ownKey = uploadImageAs(dmToken, campaign.getId());
        CampaignLoreCreateDTO createReq = CampaignLoreCreateDTO.builder()
                .category("persona")
                .title("Persona Transição")
                .imageUrl(ownKey)
                .data(new HashMap<>())
                .build();
        MvcResult res = mockMvc.perform(post("/api/campaigns/{id}/lore", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID loreId = UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
        assertThat(mediaAssetRepository.findByStorageKey(ownKey)).isPresent();

        // Create NPC with portrait
        String npcKey = uploadImageAs(dmToken, campaign.getId());
        MvcResult npcRes = mockMvc.perform(post("/api/campaigns/{id}/npcs", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignNpcCreateDTO.builder().name("NPC Link").portraitUrl(npcKey).build())))
                .andExpect(status().isCreated())
                .andReturn();
        UUID npcId = UUID.fromString(objectMapper.readTree(npcRes.getResponse().getContentAsString()).get("id").asText());

        // Update persona adding data.npcId -> deletes ownKey
        CampaignLoreCreateDTO updateReq = CampaignLoreCreateDTO.builder()
                .category("persona")
                .title("Persona Transição")
                .data(Map.of("npcId", npcId.toString()))
                .build();
        mockMvc.perform(put("/api/campaigns/{id}/lore/{loreId}", campaign.getId(), loreId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageKey").doesNotExist())
                .andExpect(jsonPath("$.imageUrl").value(org.hamcrest.Matchers.endsWith("/" + npcKey)));

        assertThat(mediaAssetRepository.findByStorageKey(ownKey)).isEmpty();
        verify(fileStorageService, times(1)).remove(ownKey);
        assertThat(mediaAssetRepository.findByStorageKey(npcKey)).isPresent();

        // 2. Legacy persona whose image_url equals the NPC key
        CampaignLore legacyPersona = campaignLoreRepository.save(CampaignLore.builder()
                .campaign(campaign)
                .category("persona")
                .title("Legacy Persona")
                .imageUrl(npcKey)
                .data(Map.of("npcId", npcId.toString()))
                .build());

        // Update legacy persona -> column becomes null without calling release on npcKey
        mockMvc.perform(put("/api/campaigns/{id}/lore/{loreId}", campaign.getId(), legacyPersona.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CampaignLoreCreateDTO.builder().category("persona").title("Legacy Updated").data(Map.of("npcId", npcId.toString())).build())))
                .andExpect(status().isOk());

        CampaignLore reloadedLegacy = campaignLoreRepository.findById(legacyPersona.getId()).orElseThrow();
        assertThat(reloadedLegacy.getImageUrl()).isNull();
        assertThat(mediaAssetRepository.findByStorageKey(npcKey)).isPresent();
        verify(fileStorageService, never()).remove(npcKey);

        // 3. Delete persona linked to NPC -> does not affect NPC asset
        mockMvc.perform(delete("/api/campaigns/{id}/lore/{loreId}", campaign.getId(), loreId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        assertThat(mediaAssetRepository.findByStorageKey(npcKey)).isPresent();
        verify(fileStorageService, never()).remove(npcKey);
    }
}
