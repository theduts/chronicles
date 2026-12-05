package com.chronicles.controller;

import com.chronicles.domain.*;
import com.chronicles.dto.CampaignChronicleCreateDTO;
import com.chronicles.dto.campaign.CampaignRequest;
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
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ChronicleCampaignImageTest {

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
    private CampaignChronicleRepository campaignChronicleRepository;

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
        jdbcTemplate.update("DELETE FROM campaign_chronicles WHERE campaign_id IN (?, ?)",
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
        g.setColor(Color.MAGENTA);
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
    // TASK 1: Chronicle Image Tests
    // ==========================================

    @Test
    @DisplayName("Crônica: POST com chave PENDING da campanha confirma asset e retorna illustrationKey e illustrationUrl")
    void shouldCreateChronicleWithValidCampaignKey() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignChronicleCreateDTO req = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("A Primeira Aventura")
                .sessionDate(LocalDate.now())
                .location("Taverna")
                .mission("Iniciar a busca")
                .illustrationUrl(key)
                .narrative("A história começou...")
                .build();

        mockMvc.perform(post("/api/campaigns/{id}/chronicles", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.illustrationKey").value(key))
                .andExpect(jsonPath("$.illustrationUrl").value(org.hamcrest.Matchers.endsWith("/" + key)));

        MediaAsset asset = mediaAssetRepository.findByStorageKey(key).orElseThrow();
        assertThat(asset.getStatus()).isEqualTo(MediaAssetStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Crônica: POST com data URL, URL externa ou chave malformada responde 400 com errors.illustrationUrl")
    void shouldRejectInvalidChronicleIllustrationUrl() throws Exception {
        // Data URL
        CampaignChronicleCreateDTO dataUrlReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão Inválida")
                .illustrationUrl("data:image/png;base64,iVBORw0KGgoAAAANSUhEUg==")
                .narrative("Narrativa de teste")
                .build();

        mockMvc.perform(post("/api/campaigns/{id}/chronicles", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dataUrlReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.illustrationUrl").exists());

        // External URL
        CampaignChronicleCreateDTO externalUrlReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão Inválida")
                .illustrationUrl("https://example.com/illustration.png")
                .narrative("Narrativa de teste")
                .build();

        mockMvc.perform(post("/api/campaigns/{id}/chronicles", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(externalUrlReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.illustrationUrl").exists());
    }

    @Test
    @DisplayName("Crônica: POST com chave pessoal ou de outra campanha responde 400")
    void shouldRejectPersonalOrOtherCampaignKeyForChronicle() throws Exception {
        // Personal key (no campaign)
        String personalKey = uploadImageAs(dmToken, null);

        CampaignChronicleCreateDTO personalKeyReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão com Chave Pessoal")
                .illustrationUrl(personalKey)
                .narrative("Narrativa")
                .build();

        mockMvc.perform(post("/api/campaigns/{id}/chronicles", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(personalKeyReq)))
                .andExpect(status().isBadRequest());

        // Other campaign key
        String otherCampaignKey = uploadImageAs(otherDmToken, otherCampaign.getId());

        CampaignChronicleCreateDTO otherCampReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão com Chave de Outra Campanha")
                .illustrationUrl(otherCampaignKey)
                .narrative("Narrativa")
                .build();

        mockMvc.perform(post("/api/campaigns/{id}/chronicles", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(otherCampReq)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Crônica: PUT reenviando a mesma chave preserva o asset")
    void shouldPreserveChronicleAssetWhenKeepingKey() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignChronicleCreateDTO createReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão 1")
                .illustrationUrl(key)
                .narrative("Narrativa inicial")
                .build();

        MvcResult createRes = mockMvc.perform(post("/api/campaigns/{id}/chronicles", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn();

        UUID chronicleId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText());

        // Update keeping the key
        CampaignChronicleCreateDTO updateReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão 1 Atualizada")
                .illustrationUrl(key)
                .narrative("Narrativa atualizada")
                .build();

        mockMvc.perform(put("/api/campaigns/{id}/chronicles/{chronicleId}", campaign.getId(), chronicleId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.illustrationKey").value(key));

        assertThat(mediaAssetRepository.findByStorageKey(key)).isPresent();
        verify(fileStorageService, never()).remove(key);
    }

    @Test
    @DisplayName("Crônica: PUT com nova chave apaga asset anterior e confirma o novo")
    void shouldSwapChronicleAssetAndFreeOldAsset() throws Exception {
        String key1 = uploadImageAs(dmToken, campaign.getId());

        CampaignChronicleCreateDTO createReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão 1")
                .illustrationUrl(key1)
                .narrative("Narrativa inicial")
                .build();

        MvcResult createRes = mockMvc.perform(post("/api/campaigns/{id}/chronicles", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn();

        UUID chronicleId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText());

        String key2 = uploadImageAs(dmToken, campaign.getId());

        CampaignChronicleCreateDTO updateReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão 1 com Nova Imagem")
                .illustrationUrl(key2)
                .narrative("Narrativa atualizada")
                .build();

        mockMvc.perform(put("/api/campaigns/{id}/chronicles/{chronicleId}", campaign.getId(), chronicleId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.illustrationKey").value(key2));

        assertThat(mediaAssetRepository.findByStorageKey(key1)).isEmpty();
        verify(fileStorageService, times(1)).remove(key1);

        MediaAsset asset2 = mediaAssetRepository.findByStorageKey(key2).orElseThrow();
        assertThat(asset2.getStatus()).isEqualTo(MediaAssetStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Crônica: PUT com illustrationUrl null apaga asset anterior e libera cota")
    void shouldRemoveChronicleAssetWhenNull() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignChronicleCreateDTO createReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão 1")
                .illustrationUrl(key)
                .narrative("Narrativa inicial")
                .build();

        MvcResult createRes = mockMvc.perform(post("/api/campaigns/{id}/chronicles", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn();

        UUID chronicleId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText());

        CampaignChronicleCreateDTO updateReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão 1 Sem Imagem")
                .illustrationUrl(null)
                .narrative("Narrativa sem imagem")
                .build();

        mockMvc.perform(put("/api/campaigns/{id}/chronicles/{chronicleId}", campaign.getId(), chronicleId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.illustrationKey").doesNotExist())
                .andExpect(jsonPath("$.illustrationUrl").doesNotExist());

        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, times(1)).remove(key);
    }

    @Test
    @DisplayName("Crônica: DELETE da crônica com ilustração apaga asset no banco e no storage")
    void shouldReleaseChronicleAssetOnDelete() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignChronicleCreateDTO createReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão Para Excluir")
                .illustrationUrl(key)
                .narrative("Narrativa")
                .build();

        MvcResult createRes = mockMvc.perform(post("/api/campaigns/{id}/chronicles", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn();

        UUID chronicleId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText());

        mockMvc.perform(delete("/api/campaigns/{id}/chronicles/{chronicleId}", campaign.getId(), chronicleId)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, times(1)).remove(key);
    }

    @Test
    @DisplayName("Crônica: Admin alheio removendo a ilustração gera log [MEDIA-AUDIT] ENTITY_IMAGE_REMOVE_ADMIN")
    void shouldAuditWhenAdminRemovesForeignChronicleIllustration(CapturedOutput output) throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignChronicleCreateDTO createReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão Original")
                .illustrationUrl(key)
                .narrative("Narrativa")
                .build();

        MvcResult createRes = mockMvc.perform(post("/api/campaigns/{id}/chronicles", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn();

        UUID chronicleId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText());

        // Admin updates removing the image
        CampaignChronicleCreateDTO updateReq = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão Limpa por Admin")
                .illustrationUrl(null)
                .narrative("Narrativa")
                .build();

        mockMvc.perform(put("/api/campaigns/{id}/chronicles/{chronicleId}", campaign.getId(), chronicleId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk());

        assertThat(output.getOut()).contains("[MEDIA-AUDIT] action=ENTITY_IMAGE_REMOVE_ADMIN");
        assertThat(output.getOut()).contains("entity=chronicle");
        assertThat(output.getOut()).contains("key=" + key);
    }

    // ==========================================
    // TASK 2: Campaign Illustration Tests
    // ==========================================

    @Test
    @DisplayName("Campanha: POST com ilustracao preenchida responde 400 'Envie a ilustração depois de criar a campanha.'")
    void shouldRejectCampaignCreateWithIllustration() throws Exception {
        CampaignRequest req = CampaignRequest.builder()
                .name("Nova Campanha")
                .subtitulo("Sub")
                .universo("Fantasia")
                .ilustracao(UUID.randomUUID() + ".png")
                .build();

        mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Envie a ilustração depois de criar a campanha."));

        // Creating without illustration succeeds
        CampaignRequest validReq = CampaignRequest.builder()
                .name("Nova Campanha Válida")
                .subtitulo("Sub")
                .universo("Fantasia")
                .build();

        mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.illustrationKey").doesNotExist());
    }

    @Test
    @DisplayName("Campanha: PUT com chave PENDING da campanha confirma asset e retorna illustrationKey e URLs")
    void shouldUpdateCampaignWithValidCampaignKey() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignRequest req = CampaignRequest.builder()
                .name(campaign.getName())
                .subtitulo("Sub Atualizado")
                .universo("Fantasia")
                .ilustracao(key)
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.illustrationKey").value(key))
                .andExpect(jsonPath("$.illustrationUrl").value(org.hamcrest.Matchers.endsWith("/" + key)))
                .andExpect(jsonPath("$.ilustracao").value(org.hamcrest.Matchers.endsWith("/" + key)))
                .andExpect(jsonPath("$.ilustration_url").value(org.hamcrest.Matchers.endsWith("/" + key)));

        MediaAsset asset = mediaAssetRepository.findByStorageKey(key).orElseThrow();
        assertThat(asset.getStatus()).isEqualTo(MediaAssetStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Campanha: PUT com data URL ou URL externa responde 400 com errors.ilustracao")
    void shouldRejectInvalidCampaignIlustracao() throws Exception {
        CampaignRequest dataUrlReq = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao("data:image/png;base64,iVBORw0KGgoAAAANSUhEUg==")
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dataUrlReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.ilustracao").exists());

        CampaignRequest externalUrlReq = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao("https://example.com/banner.png")
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(externalUrlReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.ilustracao").exists());
    }

    @Test
    @DisplayName("Campanha: PUT com chave pessoal ou de outra campanha responde 400")
    void shouldRejectPersonalOrOtherCampaignKeyForCampaign() throws Exception {
        String personalKey = uploadImageAs(dmToken, null);

        CampaignRequest personalKeyReq = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao(personalKey)
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(personalKeyReq)))
                .andExpect(status().isBadRequest());

        String otherCampKey = uploadImageAs(otherDmToken, otherCampaign.getId());

        CampaignRequest otherCampReq = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao(otherCampKey)
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(otherCampReq)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Campanha: PUT reenviando a mesma chave preserva o asset")
    void shouldPreserveCampaignAssetWhenKeepingKey() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignRequest setReq = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao(key)
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(setReq)))
                .andExpect(status().isOk());

        // Update keeping the key
        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(setReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.illustrationKey").value(key));

        assertThat(mediaAssetRepository.findByStorageKey(key)).isPresent();
        verify(fileStorageService, never()).remove(key);
    }

    @Test
    @DisplayName("Campanha: PUT com nova chave apaga asset anterior e confirma o novo")
    void shouldSwapCampaignAssetAndFreeOldAsset() throws Exception {
        String key1 = uploadImageAs(dmToken, campaign.getId());

        CampaignRequest req1 = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao(key1)
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req1)))
                .andExpect(status().isOk());

        String key2 = uploadImageAs(dmToken, campaign.getId());

        CampaignRequest req2 = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao(key2)
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.illustrationKey").value(key2));

        assertThat(mediaAssetRepository.findByStorageKey(key1)).isEmpty();
        verify(fileStorageService, times(1)).remove(key1);

        MediaAsset asset2 = mediaAssetRepository.findByStorageKey(key2).orElseThrow();
        assertThat(asset2.getStatus()).isEqualTo(MediaAssetStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Campanha: PUT com ilustracao null apaga asset anterior e libera cota")
    void shouldRemoveCampaignAssetWhenNull() throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignRequest setReq = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao(key)
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(setReq)))
                .andExpect(status().isOk());

        CampaignRequest clearReq = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao(null)
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(clearReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.illustrationKey").doesNotExist())
                .andExpect(jsonPath("$.illustrationUrl").doesNotExist());

        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, times(1)).remove(key);
    }

    @Test
    @DisplayName("Campanha: Admin alheio removendo a ilustração gera log [MEDIA-AUDIT] ENTITY_IMAGE_REMOVE_ADMIN")
    void shouldAuditWhenAdminRemovesForeignCampaignIllustration(CapturedOutput output) throws Exception {
        String key = uploadImageAs(dmToken, campaign.getId());

        CampaignRequest setReq = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao(key)
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(setReq)))
                .andExpect(status().isOk());

        CampaignRequest clearReq = CampaignRequest.builder()
                .name(campaign.getName())
                .ilustracao(null)
                .build();

        mockMvc.perform(put("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(clearReq)))
                .andExpect(status().isOk());

        assertThat(output.getOut()).contains("[MEDIA-AUDIT] action=ENTITY_IMAGE_REMOVE_ADMIN");
        assertThat(output.getOut()).contains("entity=campaign");
        assertThat(output.getOut()).contains("key=" + key);
    }
}
