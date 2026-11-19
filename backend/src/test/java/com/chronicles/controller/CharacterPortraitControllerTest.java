package com.chronicles.controller;

import com.chronicles.domain.*;
import com.chronicles.domain.Character;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.dto.character.PortraitRequest;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.chronicles.service.FileStorageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CharacterPortraitControllerTest {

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
    private CharacterRepository characterRepository;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User owner;
    private String ownerToken;

    private User otherUser;
    private String otherToken;

    private User dmUser;
    private String dmToken;

    private User adminUser;
    private String adminToken;

    private Campaign campaign;
    private Character character;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);

        owner = userRepository.save(User.builder()
                .username("owner_" + unique)
                .email("owner_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        ownerToken = "Bearer " + jwtService.generateToken(owner);

        otherUser = userRepository.save(User.builder()
                .username("other_" + unique)
                .email("other_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        otherToken = "Bearer " + jwtService.generateToken(otherUser);

        dmUser = userRepository.save(User.builder()
                .username("dm_" + unique)
                .email("dm_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        dmToken = "Bearer " + jwtService.generateToken(dmUser);

        adminUser = userRepository.save(User.builder()
                .username("admin_" + unique)
                .email("admin_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_ADMIN)
                .isActive(true)
                .build());
        adminToken = "Bearer " + jwtService.generateToken(adminUser);

        campaign = campaignRepository.save(Campaign.builder()
                .name("Campanha " + unique)
                .dm(dmUser)
                .inviteCode("INV-" + unique)
                .build());

        character = characterRepository.save(Character.builder()
                .name("Herói " + unique)
                .user(owner)
                .campaignId(campaign.getId())
                .currentLevel(1)
                .xp(0)
                .isPendingReview(false)
                .sheet(new com.chronicles.domain.jsonb.CharacterSheet())
                .build());
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM character_review_tickets");
        jdbcTemplate.update("DELETE FROM characters");
        jdbcTemplate.update("DELETE FROM campaigns");
        jdbcTemplate.update("DELETE FROM media_assets");
        jdbcTemplate.update("DELETE FROM media_upload_attempts");
        jdbcTemplate.update("DELETE FROM users");
    }

    private byte[] createValidPngBytes() throws Exception {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 10, 10);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    private String uploadImageAs(String token) throws Exception {
        byte[] bytes = createValidPngBytes();
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "test.png",
                MediaType.IMAGE_PNG_VALUE,
                bytes
        );

        MvcResult result = mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.get("key").asText();
    }

    @Test
    @DisplayName("D-01/FR-IMG-12: Dono troca retrato com sucesso e asset vira CONFIRMED sem abrir ticket")
    void shouldUpdatePortraitSuccessfully() throws Exception {
        String key = uploadImageAs(ownerToken);

        MvcResult result = mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest(key))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portraitKey").value(key))
                .andExpect(jsonPath("$.portraitUrl").value(org.hamcrest.Matchers.endsWith("/" + key)))
                .andReturn();

        MediaAsset asset = mediaAssetRepository.findByStorageKey(key).orElseThrow();
        assertThat(asset.getStatus()).isEqualTo(MediaAssetStatus.CONFIRMED);
        assertThat(asset.getConfirmedAt()).isNotNull();

        Integer ticketCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM character_review_tickets WHERE character_id = ?",
                Integer.class,
                character.getId()
        );
        assertThat(ticketCount).isZero();
    }

    @Test
    @DisplayName("D-01/Trocou apaga: Trocar o retrato de novo apaga asset anterior e remove do storage após commit")
    void shouldDeleteOldAssetWhenSwappingPortrait() throws Exception {
        String firstKey = uploadImageAs(ownerToken);

        mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest(firstKey))))
                .andExpect(status().isOk());

        String secondKey = uploadImageAs(ownerToken);

        mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest(secondKey))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portraitKey").value(secondKey));

        assertThat(mediaAssetRepository.findByStorageKey(firstKey)).isEmpty();
        verify(fileStorageService, times(1)).remove(firstKey);

        MediaAsset secondAsset = mediaAssetRepository.findByStorageKey(secondKey).orElseThrow();
        assertThat(secondAsset.getStatus()).isEqualTo(MediaAssetStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Pitfall 4/D-01: PUT /api/characters/{id} (salvar da ficha) nunca altera a coluna portrait_url")
    void shouldNotOverwritePortraitWhenSavingCharacterSheet() throws Exception {
        String key = uploadImageAs(ownerToken);

        mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest(key))))
                .andExpect(status().isOk());

        CharacterRequest sheetRequest = CharacterRequest.builder()
                .name("Herói com Nome Atualizado")
                .race("Humano")
                .classKit("Guerreiro")
                .portraitUrl("https://evil.example.com/malicious.png")
                .build();

        mockMvc.perform(put("/api/characters/{id}", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sheetRequest)))
                .andExpect(status().isOk());

        Character updated = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(updated.getPortraitUrl()).isEqualTo(key);
    }

    @Test
    @DisplayName("FR-IMG-11: PUT de retrato com chave inexistente responde 400 com mensagem padrão")
    void shouldRejectNonExistentKey() throws Exception {
        String fakeKey = UUID.randomUUID() + ".png";

        mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest(fakeKey))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Imagem inválida ou já em uso. Envie a imagem novamente."));
    }

    @Test
    @DisplayName("D-05/D-08: PUT de retrato por quem não é o dono (DM ou Admin) responde 403")
    void shouldRejectNonOwnerSwappingPortrait() throws Exception {
        String key = uploadImageAs(ownerToken);

        mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest(key))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Só o dono do personagem pode trocar o retrato."));

        mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest(key))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Só o dono do personagem pode trocar o retrato."));
    }

    @Test
    @DisplayName("FR-IMG-12: PUT de retrato com chave vazia responde 400 com erro de validação")
    void shouldRejectEmptyKey() throws Exception {
        mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest("   "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.portraitUrl").value("Envie uma imagem para trocar o retrato."));
    }

    @Test
    @DisplayName("GET /api/characters/{id} devolve portraitKey e portraitUrl; sem retrato não devolve os campos")
    void shouldReturnPortraitKeyAndUrlOrOmitThem() throws Exception {
        // Without portrait
        mockMvc.perform(get("/api/characters/{id}", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portraitKey").doesNotExist())
                .andExpect(jsonPath("$.portraitUrl").doesNotExist());

        // Set portrait
        String key = uploadImageAs(ownerToken);
        mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest(key))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/characters/{id}", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portraitKey").value(key))
                .andExpect(jsonPath("$.portraitUrl").value(org.hamcrest.Matchers.endsWith("/" + key)));
    }
}
