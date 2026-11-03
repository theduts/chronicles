package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.ProcessedImage;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@TestPropertySource(properties = {
        "media.quota.personal-bytes=2500",
        "media.quota.campaign-bytes=4000"
})
class MediaAssetQuotaTest {

    @Autowired
    private MediaAssetService mediaAssetService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User testUser;
    private Campaign testCampaign;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        testUser = userRepository.save(User.builder()
                .username("quota_user_" + unique)
                .email("quota_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());

        testCampaign = campaignRepository.save(Campaign.builder()
                .name("Campanha Quota " + unique)
                .dm(testUser)
                .inviteCode("INV-Q-" + unique)
                .build());
    }

    @AfterEach
    void tearDown() {
        if (testCampaign != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE campaign_id = ?", testCampaign.getId());
            jdbcTemplate.update("DELETE FROM campaigns WHERE id = ?", testCampaign.getId());
        }
        if (testUser != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", testUser.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", testUser.getId());
        }
    }

    private ProcessedImage dummyImage(int sizeBytes) {
        return new ProcessedImage(new byte[sizeBytes], "image/png", "png", 10, 10);
    }

    @Test
    @DisplayName("quotaMessage formata uso com 1 casa decimal e vírgula e limite inteiro")
    void quotaMessage_formatsCorrectly() {
        String campaignMsg = MediaAssetService.quotaMessage("campanha", 102_970_163, 104_857_600);
        assertThat(campaignMsg).isEqualTo("Cota da campanha cheia (98,2 de 100 MB). Remova imagens para liberar espaço.");

        String personalMsg = MediaAssetService.quotaMessage("pessoal", 30_932_992, 31_457_280);
        assertThat(personalMsg).isEqualTo("Cota pessoal cheia (29,5 de 30 MB). Remova imagens para liberar espaço.");
    }

    @Test
    @DisplayName("Fronteira da cota pessoal: 1000 + 1500 = 2500 aceito; +1 byte responde 409")
    void reserve_personalQuotaBoundary() {
        MediaAsset asset1 = mediaAssetService.reserve(testUser.getId(), null, dummyImage(1000));
        assertThat(asset1.getSizeBytes()).isEqualTo(1000);

        MediaAsset asset2 = mediaAssetService.reserve(testUser.getId(), null, dummyImage(1500));
        assertThat(asset2.getSizeBytes()).isEqualTo(1500);

        assertThatThrownBy(() -> mediaAssetService.reserve(testUser.getId(), null, dummyImage(1)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(rse.getReason()).contains("Cota pessoal cheia");
                    assertThat(rse.getReason()).contains("Remova imagens para liberar espaço.");
                });
    }

    @Test
    @DisplayName("Isolamento de cotas: assets de campanha não afetam cota pessoal e vice-versa")
    void reserve_campaignAndPersonalQuotaIsolation() {
        // Enche a cota de campanha (4000 bytes)
        mediaAssetService.reserve(testUser.getId(), testCampaign.getId(), dummyImage(4000));

        // Cota pessoal de 2500 ainda deve estar completamente livre
        MediaAsset personalAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(2500));
        assertThat(personalAsset).isNotNull();

        // Tentativa adicional na campanha deve falhar com 409 Cota da campanha cheia
        assertThatThrownBy(() -> mediaAssetService.reserve(testUser.getId(), testCampaign.getId(), dummyImage(1)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(rse.getReason()).contains("Cota da campanha cheia");
                });
    }

    @Test
    @DisplayName("assertQuotaHasRoom passa quando used < limit e lança 409 quando used >= limit")
    void assertQuotaHasRoom_boundaryChecks() {
        // Inicialmente vazio -> deve passar
        mediaAssetService.assertQuotaHasRoom(testUser.getId(), null);

        // Preenche até 2499 -> deve passar
        mediaAssetService.reserve(testUser.getId(), null, dummyImage(2499));
        mediaAssetService.assertQuotaHasRoom(testUser.getId(), null);

        // Preenche +1 byte -> 2500 (used == limit) -> assertQuotaHasRoom lança 409
        mediaAssetService.reserve(testUser.getId(), null, dummyImage(1));
        assertThatThrownBy(() -> mediaAssetService.assertQuotaHasRoom(testUser.getId(), null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                });
    }
}
