package com.chronicles.controller;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.chronicles.service.FileStorageService;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AdminMediaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private FileStorageService fileStorageService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User adminUser;
    private String adminToken;

    private User dmUser;
    private String dmToken;

    private User playerUser;
    private String playerToken;

    private Campaign campaign;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);

        adminUser = userRepository.save(User.builder()
                .username("admin_" + unique)
                .email("admin_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_ADMIN)
                .isActive(true)
                .build());
        adminToken = "Bearer " + jwtService.generateToken(adminUser);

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

        campaign = campaignRepository.save(Campaign.builder()
                .name("Campanha Admin " + unique)
                .dm(dmUser)
                .inviteCode(unique.toUpperCase())
                .isActive(true)
                .build());
    }

    @AfterEach
    void tearDown() {
        if (campaign != null) {
            jdbcTemplate.update("DELETE FROM campaign_chronicles WHERE campaign_id = ?", campaign.getId());
            jdbcTemplate.update("DELETE FROM campaign_lore WHERE campaign_id = ?", campaign.getId());
            jdbcTemplate.update("DELETE FROM campaign_npcs WHERE campaign_id = ?", campaign.getId());
            jdbcTemplate.update("DELETE FROM campaigns WHERE id = ?", campaign.getId());
        }
        if (playerUser != null) {
            jdbcTemplate.update("DELETE FROM characters WHERE user_id = ?", playerUser.getId());
        }
        jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id IN (?, ?, ?)",
                playerUser.getId(), dmUser.getId(), adminUser.getId());
        jdbcTemplate.update("DELETE FROM media_upload_attempts WHERE user_id IN (?, ?, ?)",
                playerUser.getId(), dmUser.getId(), adminUser.getId());
        if (playerUser != null) {
            userRepository.deleteById(playerUser.getId());
        }
        if (dmUser != null) {
            userRepository.deleteById(dmUser.getId());
        }
        if (adminUser != null) {
            userRepository.deleteById(adminUser.getId());
        }
    }

    private void insertConfirmedAsset(String key, UUID ownerId, UUID campaignId, long sizeBytes) {
        jdbcTemplate.update(
                "INSERT INTO media_assets (id, storage_key, content_type, size_bytes, width, height, owner_id, campaign_id, status, created_at, confirmed_at) " +
                        "VALUES (?, ?, 'image/png', ?, 100, 100, ?, ?, 'CONFIRMED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), key, sizeBytes, ownerId, campaignId
        );
    }

    @Test
    @DisplayName("Admin remove imagem de NPC: limpa coluna, apaga asset, remove do storage, libera cota e audita (D-08, D-09)")
    void adminDelete_npcPortrait_clearsReference_deletesAssetAndStorage_decreasesQuota_andAudits(CapturedOutput output) throws Exception {
        String key = UUID.randomUUID() + ".png";
        long size = 50000L;
        insertConfirmedAsset(key, dmUser.getId(), campaign.getId(), size);

        UUID npcId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO campaign_npcs (id, campaign_id, name, portrait_url, is_persona) VALUES (?, ?, 'NPC Alvo', ?, false)",
                npcId, campaign.getId(), key
        );

        long quotaBefore = mediaAssetRepository.sumCampaignBytes(campaign.getId());
        assertThat(quotaBefore).isEqualTo(size);

        mockMvc.perform(delete("/api/admin/images/{key}", key)
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        String currentPortrait = jdbcTemplate.queryForObject(
                "SELECT portrait_url FROM campaign_npcs WHERE id = ?", String.class, npcId
        );
        assertThat(currentPortrait).isNull();
        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, atLeastOnce()).remove(key);

        long quotaAfter = mediaAssetRepository.sumCampaignBytes(campaign.getId());
        assertThat(quotaAfter).isZero();

        String auditLine = output.getAll().lines()
                .filter(l -> l.contains("[MEDIA-AUDIT]") && l.contains("action=IMAGE_REMOVE_ADMIN"))
                .findFirst()
                .orElseThrow();

        assertThat(auditLine).contains(
                "[MEDIA-AUDIT] action=IMAGE_REMOVE_ADMIN actorId=" + adminUser.getId()
                        + " actorRole=ROLE_ADMIN entity=npc entityId=" + npcId
                        + " campaignId=" + campaign.getId()
                        + " imageOwnerId=" + dmUser.getId()
                        + " key=" + key
        );
        assertThat(auditLine).doesNotContain("@");
    }

    @Test
    @DisplayName("Admin remove imagem de personagem: limpa coluna, apaga asset, remove do storage e audita")
    void adminDelete_characterPortrait_clearsReference_deletesAssetAndStorage_andAudits(CapturedOutput output) throws Exception {
        String key = UUID.randomUUID() + ".png";
        insertConfirmedAsset(key, playerUser.getId(), null, 30000L);

        UUID charId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO characters (id, user_id, name, portrait_url, current_level, xp, is_pending_review, sheet) " +
                        "VALUES (?, ?, 'Herói Alvo', ?, 1, 0, false, '{}'::jsonb)",
                charId, playerUser.getId(), key
        );

        mockMvc.perform(delete("/api/admin/images/{key}", key)
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        String currentPortrait = jdbcTemplate.queryForObject(
                "SELECT portrait_url FROM characters WHERE id = ?", String.class, charId
        );
        assertThat(currentPortrait).isNull();
        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, atLeastOnce()).remove(key);

        String auditLine = output.getAll().lines()
                .filter(l -> l.contains("[MEDIA-AUDIT]") && l.contains("action=IMAGE_REMOVE_ADMIN"))
                .findFirst()
                .orElseThrow();

        assertThat(auditLine).contains(
                "[MEDIA-AUDIT] action=IMAGE_REMOVE_ADMIN actorId=" + adminUser.getId()
                        + " actorRole=ROLE_ADMIN entity=character entityId=" + charId
                        + " campaignId=none"
                        + " imageOwnerId=" + playerUser.getId()
                        + " key=" + key
        );
        assertThat(auditLine).doesNotContain("@");
    }

    @Test
    @DisplayName("Admin remove ilustração de campanha: limpa coluna, apaga asset, remove do storage e audita")
    void adminDelete_campaignIllustration_clearsReference_deletesAssetAndStorage_andAudits(CapturedOutput output) throws Exception {
        String key = UUID.randomUUID() + ".png";
        insertConfirmedAsset(key, dmUser.getId(), campaign.getId(), 40000L);

        jdbcTemplate.update("UPDATE campaigns SET illustration_url = ? WHERE id = ?", key, campaign.getId());

        mockMvc.perform(delete("/api/admin/images/{key}", key)
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        String currentIllustration = jdbcTemplate.queryForObject(
                "SELECT illustration_url FROM campaigns WHERE id = ?", String.class, campaign.getId()
        );
        assertThat(currentIllustration).isNull();
        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, atLeastOnce()).remove(key);

        String auditLine = output.getAll().lines()
                .filter(l -> l.contains("[MEDIA-AUDIT]") && l.contains("action=IMAGE_REMOVE_ADMIN"))
                .findFirst()
                .orElseThrow();

        assertThat(auditLine).contains(
                "[MEDIA-AUDIT] action=IMAGE_REMOVE_ADMIN actorId=" + adminUser.getId()
                        + " actorRole=ROLE_ADMIN entity=campaign entityId=" + campaign.getId()
                        + " campaignId=" + campaign.getId()
                        + " imageOwnerId=" + dmUser.getId()
                        + " key=" + key
        );
        assertThat(auditLine).doesNotContain("@");
    }

    @Test
    @DisplayName("Admin remove asset não referenciado (upload pendente): apaga asset, remove do storage e audita com entity=none")
    void adminDelete_unreferencedKey_deletesAssetAndStorage_andAuditsWithEntityNone(CapturedOutput output) throws Exception {
        String key = UUID.randomUUID() + ".png";
        insertConfirmedAsset(key, playerUser.getId(), null, 25000L);

        mockMvc.perform(delete("/api/admin/images/{key}", key)
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        assertThat(mediaAssetRepository.findByStorageKey(key)).isEmpty();
        verify(fileStorageService, atLeastOnce()).remove(key);

        String auditLine = output.getAll().lines()
                .filter(l -> l.contains("[MEDIA-AUDIT]") && l.contains("action=IMAGE_REMOVE_ADMIN"))
                .findFirst()
                .orElseThrow();

        assertThat(auditLine).contains(
                "[MEDIA-AUDIT] action=IMAGE_REMOVE_ADMIN actorId=" + adminUser.getId()
                        + " actorRole=ROLE_ADMIN entity=none entityId=none campaignId=none imageOwnerId=" + playerUser.getId()
                        + " key=" + key
        );
        assertThat(auditLine).doesNotContain("@");
    }

    @Test
    @DisplayName("Mestre da campanha (ROLE_USER) chamando endpoint recebe 404 'Imagem não encontrada' e nada muda")
    void dmCaller_returns404_andChangesNothing() throws Exception {
        String key = UUID.randomUUID() + ".png";
        insertConfirmedAsset(key, dmUser.getId(), campaign.getId(), 50000L);

        UUID npcId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO campaign_npcs (id, campaign_id, name, portrait_url, is_persona) VALUES (?, ?, 'NPC Protegido', ?, false)",
                npcId, campaign.getId(), key
        );

        mockMvc.perform(delete("/api/admin/images/{key}", key)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Imagem não encontrada"));

        // Nada foi alterado
        String currentPortrait = jdbcTemplate.queryForObject(
                "SELECT portrait_url FROM campaign_npcs WHERE id = ?", String.class, npcId
        );
        assertThat(currentPortrait).isEqualTo(key);
        assertThat(mediaAssetRepository.findByStorageKey(key)).isPresent();
        verify(fileStorageService, never()).remove(key);
    }

    @Test
    @DisplayName("Chave bem-formada desconhecida retorna 404 'Imagem não encontrada' para o admin")
    void unknownKey_returns404() throws Exception {
        String unknownKey = UUID.randomUUID() + ".png";

        mockMvc.perform(delete("/api/admin/images/{key}", unknownKey)
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Imagem não encontrada"));
    }

    @Test
    @DisplayName("Chave malformada fora do padrão regex retorna 404 'Imagem não encontrada' para o admin")
    void malformedKey_returns404() throws Exception {
        mockMvc.perform(delete("/api/admin/images/{key}", "malformed-key.png")
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Imagem não encontrada"));
    }
}
