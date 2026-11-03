package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.ProcessedImage;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CampaignMediaCleanupTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private FileStorageService fileStorageService;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private MediaAssetService mediaAssetService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User dm;
    private String dmToken;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        dm = userRepository.save(User.builder()
                .username("dm_" + unique)
                .email("dm_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        dmToken = "Bearer " + jwtService.generateToken(dm);
    }

    @AfterEach
    void tearDown() {
        if (dm != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", dm.getId());
            jdbcTemplate.update("DELETE FROM campaigns WHERE dm_id = ?", dm.getId());
            userRepository.deleteById(dm.getId());
        }
    }

    private ProcessedImage dummyImage(int sizeBytes) {
        return new ProcessedImage(new byte[sizeBytes], "image/png", "png", 10, 10);
    }

    @Test
    @DisplayName("Exclusão de campanha apaga assets da campanha no banco e no storage, mantendo assets pessoais intactos")
    void deleteCampaign_deletesCampaignMediaAssetsAndRemovesFromStorage() throws Exception {
        String code = UUID.randomUUID().toString().substring(0, 8);
        Campaign campaign = campaignRepository.save(Campaign.builder()
                .name("Campanha das Brumas")
                .universe("Medieval")
                .inviteCode("INV_" + code)
                .dm(dm)
                .build());

        MediaAsset campAsset1 = mediaAssetService.reserve(dm.getId(), campaign.getId(), dummyImage(100));
        MediaAsset campAsset2 = mediaAssetService.reserve(dm.getId(), campaign.getId(), dummyImage(150));
        MediaAsset personalAsset = mediaAssetService.reserve(dm.getId(), null, dummyImage(200));

        mockMvc.perform(delete("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        assertThat(campaignRepository.findById(campaign.getId())).isEmpty();
        assertThat(mediaAssetRepository.findByStorageKey(campAsset1.getStorageKey())).isEmpty();
        assertThat(mediaAssetRepository.findByStorageKey(campAsset2.getStorageKey())).isEmpty();
        assertThat(mediaAssetRepository.findByStorageKey(personalAsset.getStorageKey())).isPresent();

        verify(fileStorageService, times(1)).remove(campAsset1.getStorageKey());
        verify(fileStorageService, times(1)).remove(campAsset2.getStorageKey());
        verify(fileStorageService, never()).remove(personalAsset.getStorageKey());
    }

    @Test
    @DisplayName("Quando a transação de exclusão é revertida, linhas são preservadas e nenhum objeto é removido do storage")
    void deleteByCampaign_rollbackPreservesRowsAndNeverRemovesFromStorage() {
        String code = UUID.randomUUID().toString().substring(0, 8);
        Campaign campaign = campaignRepository.save(Campaign.builder()
                .name("Campanha Rollback")
                .universe("Medieval")
                .inviteCode("INV_" + code)
                .dm(dm)
                .build());

        MediaAsset asset = mediaAssetService.reserve(dm.getId(), campaign.getId(), dummyImage(100));

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        try {
            txTemplate.execute(status -> {
                mediaAssetService.deleteByCampaign(campaign.getId());
                throw new RuntimeException("Simulated Rollback");
            });
        } catch (RuntimeException ignored) {}

        assertThat(mediaAssetRepository.findByStorageKey(asset.getStorageKey())).isPresent();
        verify(fileStorageService, never()).remove(asset.getStorageKey());
    }

    @Test
    @DisplayName("Campanha sem nenhum asset associado é excluída com sucesso")
    void deleteCampaign_noAssets_deletesSuccessfully() throws Exception {
        String code = UUID.randomUUID().toString().substring(0, 8);
        Campaign campaign = campaignRepository.save(Campaign.builder()
                .name("Campanha Vazia")
                .universe("Medieval")
                .inviteCode("INV_" + code)
                .dm(dm)
                .build());

        mockMvc.perform(delete("/api/campaigns/{id}", campaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        assertThat(campaignRepository.findById(campaign.getId())).isEmpty();
        verify(fileStorageService, never()).remove(any());
    }
}
