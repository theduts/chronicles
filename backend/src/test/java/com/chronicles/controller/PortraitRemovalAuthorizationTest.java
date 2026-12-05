package com.chronicles.controller;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Character;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.character.PortraitRequest;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.chronicles.service.CampaignService;
import com.chronicles.service.FileStorageService;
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
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class PortraitRemovalAuthorizationTest {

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
    private CampaignPlayerRepository campaignPlayerRepository;

    @Autowired
    private CharacterRepository characterRepository;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private CampaignService campaignService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User owner;
    private String ownerToken;

    private User dm;
    private String dmToken;

    private User otherDm;
    private String otherDmToken;

    private User stranger;
    private String strangerToken;

    private User admin;
    private String adminToken;

    private Campaign campaign;
    private Campaign otherCampaign;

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

        dm = userRepository.save(User.builder()
                .username("dm_" + unique)
                .email("dm_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        dmToken = "Bearer " + jwtService.generateToken(dm);

        otherDm = userRepository.save(User.builder()
                .username("otherdm_" + unique)
                .email("otherdm_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        otherDmToken = "Bearer " + jwtService.generateToken(otherDm);

        stranger = userRepository.save(User.builder()
                .username("stranger_" + unique)
                .email("stranger_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        strangerToken = "Bearer " + jwtService.generateToken(stranger);

        admin = userRepository.save(User.builder()
                .username("admin_" + unique)
                .email("admin_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_ADMIN)
                .isActive(true)
                .build());
        adminToken = "Bearer " + jwtService.generateToken(admin);

        campaign = campaignRepository.save(Campaign.builder()
                .name("Campanha Principal " + unique)
                .dm(dm)
                .inviteCode("CP" + unique.substring(0, 6))
                .isActive(true)
                .build());

        otherCampaign = campaignRepository.save(Campaign.builder()
                .name("Outra Campanha " + unique)
                .dm(otherDm)
                .inviteCode("OC" + unique.substring(0, 6))
                .isActive(true)
                .build());

        // Inscreve owner como jogador da campanha principal
        jdbcTemplate.update(
                "INSERT INTO campaign_players (campaign_id, user_id, joined_at) VALUES (?, ?, CURRENT_TIMESTAMP)",
                campaign.getId(), owner.getId()
        );
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM characters WHERE user_id IN (?, ?, ?, ?, ?)",
                owner.getId(), dm.getId(), otherDm.getId(), stranger.getId(), admin.getId());
        jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id IN (?, ?, ?, ?, ?)",
                owner.getId(), dm.getId(), otherDm.getId(), stranger.getId(), admin.getId());
        jdbcTemplate.update("DELETE FROM media_upload_attempts WHERE user_id IN (?, ?, ?, ?, ?)",
                owner.getId(), dm.getId(), otherDm.getId(), stranger.getId(), admin.getId());
        jdbcTemplate.update("DELETE FROM campaign_players WHERE campaign_id IN (?, ?)",
                campaign.getId(), otherCampaign.getId());
        jdbcTemplate.update("DELETE FROM campaigns WHERE id IN (?, ?)",
                campaign.getId(), otherCampaign.getId());
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?, ?, ?)",
                owner.getId(), dm.getId(), otherDm.getId(), stranger.getId(), admin.getId());
    }

    private String insertConfirmedPersonalAsset(UUID ownerId, long sizeBytes) {
        String key = UUID.randomUUID() + ".png";
        jdbcTemplate.update(
                "INSERT INTO media_assets (id, storage_key, content_type, size_bytes, width, height, owner_id, campaign_id, status, created_at, confirmed_at) " +
                        "VALUES (?, ?, 'image/png', ?, 100, 100, ?, NULL, 'CONFIRMED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), key, sizeBytes, ownerId
        );
        return key;
    }

    private Character createCharacter(User user, UUID campaignId, String portraitKey) {
        return characterRepository.save(Character.builder()
                .name("Herói Teste")
                .user(user)
                .campaignId(campaignId)
                .portraitUrl(portraitKey)
                .currentLevel(1)
                .xp(0)
                .sheet(CharacterSheet.builder().level(1).xp(0).build())
                .build());
    }

    @Test
    @DisplayName("D-03: Dono remove o próprio retrato com DELETE: 204, portrait_url nulo, asset apagado, cota liberada e sem linha de auditoria")
    void ownerDelete_removesPortrait_freesQuota_noAudit(CapturedOutput output) throws Exception {
        String key = insertConfirmedPersonalAsset(owner.getId(), 50000L);
        Character character = createCharacter(owner, campaign.getId(), key);

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());

        Character updated = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(updated.getPortraitUrl()).isNull();
        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, atLeastOnce()).remove(key);

        long quota = mediaAssetRepository.sumPersonalBytes(owner.getId());
        assertThat(quota).isZero();

        // Nenhuma linha de auditoria para ação do próprio dono
        assertThat(output.getAll()).doesNotContain("PORTRAIT_REMOVE_");
    }

    @Test
    @DisplayName("D-05, D-09: Mestre da campanha vinculada remove retrato: 204, grava linha [MEDIA-AUDIT] action=PORTRAIT_REMOVE_DM")
    void linkedDmDelete_removesPortrait_andAudits(CapturedOutput output) throws Exception {
        String key = insertConfirmedPersonalAsset(owner.getId(), 50000L);
        Character character = createCharacter(owner, campaign.getId(), key);

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        Character updated = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(updated.getPortraitUrl()).isNull();
        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, atLeastOnce()).remove(key);

        String auditLine = output.getAll().lines()
                .filter(l -> l.contains("[MEDIA-AUDIT]") && l.contains("action=PORTRAIT_REMOVE_DM"))
                .findFirst()
                .orElseThrow();

        assertThat(auditLine).contains(
                "[MEDIA-AUDIT] action=PORTRAIT_REMOVE_DM actorId=" + dm.getId()
                        + " actorRole=ROLE_USER entity=character entityId=" + character.getId()
                        + " campaignId=" + campaign.getId()
                        + " imageOwnerId=" + owner.getId()
                        + " key=" + key
        );
        assertThat(auditLine).doesNotContain("@");
    }

    @Test
    @DisplayName("D-06: Mestre tenta remover retrato após jogador sair da campanha (leaveCampaign): 404, retrato e asset mantidos")
    void linkedDmDelete_afterPlayerLeaves_returns404() throws Exception {
        String key = insertConfirmedPersonalAsset(owner.getId(), 50000L);
        Character character = createCharacter(owner, campaign.getId(), key);

        // Jogador sai da mesa
        campaignService.leaveCampaign(campaign.getId(), owner);

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Personagem não encontrado"));

        Character updated = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(updated.getPortraitUrl()).isEqualTo(key);
        assertThat(mediaAssetRepository.findByStorageKey(key)).isPresent();
        verify(fileStorageService, never()).remove(key);
    }

    @Test
    @DisplayName("D-06: Mestre tenta remover retrato após jogador ser removido da campanha (removePlayer): 404, retrato e asset mantidos")
    void linkedDmDelete_afterPlayerRemoved_returns404() throws Exception {
        String key = insertConfirmedPersonalAsset(owner.getId(), 50000L);
        Character character = createCharacter(owner, campaign.getId(), key);

        // Mestre expulsa o jogador
        campaignService.removePlayer(campaign.getId(), owner.getId(), dm);

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Personagem não encontrado"));

        Character updated = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(updated.getPortraitUrl()).isEqualTo(key);
        assertThat(mediaAssetRepository.findByStorageKey(key)).isPresent();
        verify(fileStorageService, never()).remove(key);
    }

    @Test
    @DisplayName("Mestre de outra campanha recebe 404 e nada muda")
    void otherDmDelete_returns404() throws Exception {
        String key = insertConfirmedPersonalAsset(owner.getId(), 50000L);
        Character character = createCharacter(owner, campaign.getId(), key);

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, otherDmToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Personagem não encontrado"));

        Character updated = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(updated.getPortraitUrl()).isEqualTo(key);
        assertThat(mediaAssetRepository.findByStorageKey(key)).isPresent();
        verify(fileStorageService, never()).remove(key);
    }

    @Test
    @DisplayName("Usuário estranho recebe 404 e nada muda")
    void strangerDelete_returns404() throws Exception {
        String key = insertConfirmedPersonalAsset(owner.getId(), 50000L);
        Character character = createCharacter(owner, campaign.getId(), key);

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, strangerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Personagem não encontrado"));

        Character updated = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(updated.getPortraitUrl()).isEqualTo(key);
        assertThat(mediaAssetRepository.findByStorageKey(key)).isPresent();
        verify(fileStorageService, never()).remove(key);
    }

    @Test
    @DisplayName("D-08, D-09: ROLE_ADMIN remove retrato de qualquer personagem: 204 e grava [MEDIA-AUDIT] action=PORTRAIT_REMOVE_ADMIN")
    void adminDelete_removesPortrait_andAudits(CapturedOutput output) throws Exception {
        String key = insertConfirmedPersonalAsset(owner.getId(), 50000L);
        Character character = createCharacter(owner, campaign.getId(), key);

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        Character updated = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(updated.getPortraitUrl()).isNull();
        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, atLeastOnce()).remove(key);

        String auditLine = output.getAll().lines()
                .filter(l -> l.contains("[MEDIA-AUDIT]") && l.contains("action=PORTRAIT_REMOVE_ADMIN"))
                .findFirst()
                .orElseThrow();

        assertThat(auditLine).contains(
                "[MEDIA-AUDIT] action=PORTRAIT_REMOVE_ADMIN actorId=" + admin.getId()
                        + " actorRole=ROLE_ADMIN entity=character entityId=" + character.getId()
                        + " campaignId=" + campaign.getId()
                        + " imageOwnerId=" + owner.getId()
                        + " key=" + key
        );
        assertThat(auditLine).doesNotContain("@");
    }

    @Test
    @DisplayName("ROLE_ADMIN que é o próprio dono do personagem remove retrato: 204 sem linha de auditoria")
    void adminOwnerDelete_noAudit(CapturedOutput output) throws Exception {
        String key = insertConfirmedPersonalAsset(admin.getId(), 30000L);
        Character character = createCharacter(admin, null, key);

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        Character updated = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(updated.getPortraitUrl()).isNull();
        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();

        assertThat(output.getAll()).doesNotContain("PORTRAIT_REMOVE_ADMIN");
    }

    @Test
    @DisplayName("D-05: Mestre não pode trocar retrato de jogador (PUT /portrait responde 403)")
    void dmPut_returns403() throws Exception {
        String key = insertConfirmedPersonalAsset(owner.getId(), 50000L);
        Character character = createCharacter(owner, campaign.getId(), key);

        String newKey = UUID.randomUUID() + ".png";

        mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest(newKey))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Só o dono do personagem pode trocar o retrato."));
    }

    @Test
    @DisplayName("Admin não pode trocar retrato alheio (PUT /portrait responde 403)")
    void adminPut_returns403() throws Exception {
        String key = insertConfirmedPersonalAsset(owner.getId(), 50000L);
        Character character = createCharacter(owner, campaign.getId(), key);

        String newKey = UUID.randomUUID() + ".png";

        mockMvc.perform(put("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PortraitRequest(newKey))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Só o dono do personagem pode trocar o retrato."));
    }

    @Test
    @DisplayName("DELETE de retrato em personagem sem retrato responde 204 sem auditoria (idempotente)")
    void delete_characterWithoutPortrait_returns204_noAudit(CapturedOutput output) throws Exception {
        Character character = createCharacter(owner, campaign.getId(), null);

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/characters/{id}/portrait", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        assertThat(output.getAll()).doesNotContain("PORTRAIT_REMOVE_");
    }
}
