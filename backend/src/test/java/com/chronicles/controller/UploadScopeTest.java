package com.chronicles.controller;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.media.ImageProcessingService;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.chronicles.service.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UploadScopeTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private FileStorageService fileStorageService;

    @SpyBean
    private ImageProcessingService imageProcessingService;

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

    private User dmUser;
    private User otherDmUser;
    private User adminUser;
    private Campaign dmCampaign;

    private String dmToken;
    private String otherDmToken;
    private String adminToken;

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

        otherDmUser = userRepository.save(User.builder()
                .username("other_" + unique)
                .email("other_" + unique + "@chronicles.com")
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

        dmCampaign = campaignRepository.save(Campaign.builder()
                .name("Campanha do DM " + unique)
                .dm(dmUser)
                .inviteCode("INV-" + unique)
                .build());
    }

    @AfterEach
    void tearDown() {
        if (dmCampaign != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE campaign_id = ?", dmCampaign.getId());
            jdbcTemplate.update("DELETE FROM campaigns WHERE id = ?", dmCampaign.getId());
        }
        if (dmUser != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", dmUser.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", dmUser.getId());
        }
        if (otherDmUser != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", otherDmUser.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", otherDmUser.getId());
        }
        if (adminUser != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", adminUser.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", adminUser.getId());
        }
    }

    private byte[] createValidPngBytes() throws Exception {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 10, 10);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    @Test
    @DisplayName("Upload sem campaignId cria asset pessoal (campaign_id nulo)")
    void uploadImage_noCampaignId_createsPersonalAsset() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "personal.png", "image/png", createValidPngBytes()
        );

        MvcResult result = mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").exists())
                .andReturn();

        String responseJson = result.getResponse().getContentAsString();
        String key = com.jayway.jsonpath.JsonPath.read(responseJson, "$.key");

        Optional<MediaAsset> assetOpt = mediaAssetRepository.findByStorageKey(key);
        assertThat(assetOpt).isPresent();
        MediaAsset asset = assetOpt.get();
        assertThat(asset.getOwnerId()).isEqualTo(dmUser.getId());
        assertThat(asset.getCampaignId()).isNull();
    }

    @Test
    @DisplayName("Upload com campaignId do próprio Mestre cria asset com campaign_id")
    void uploadImage_ownCampaignId_createsCampaignAsset() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "campaign.png", "image/png", createValidPngBytes()
        );

        MvcResult result = mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .param("campaignId", dmCampaign.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").exists())
                .andReturn();

        String responseJson = result.getResponse().getContentAsString();
        String key = com.jayway.jsonpath.JsonPath.read(responseJson, "$.key");

        Optional<MediaAsset> assetOpt = mediaAssetRepository.findByStorageKey(key);
        assertThat(assetOpt).isPresent();
        MediaAsset asset = assetOpt.get();
        assertThat(asset.getOwnerId()).isEqualTo(dmUser.getId());
        assertThat(asset.getCampaignId()).isEqualTo(dmCampaign.getId());
    }

    @Test
    @DisplayName("Upload com campaignId de outro Mestre responde 403 e não chama ImageProcessingService")
    void uploadImage_otherDmCampaignId_returns403() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "campaign.png", "image/png", createValidPngBytes()
        );

        mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .param("campaignId", dmCampaign.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, otherDmToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Só o Mestre da campanha pode enviar imagens para ela."));

        verify(imageProcessingService, never()).process(any());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM media_assets WHERE campaign_id = ?",
                Integer.class,
                dmCampaign.getId()
        );
        assertThat(count).isZero();
    }

    @Test
    @DisplayName("Upload por ROLE_ADMIN em campanha alheia responde 403 (sem exceção de admin)")
    void uploadImage_adminOnOtherDmCampaignId_returns403() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "campaign.png", "image/png", createValidPngBytes()
        );

        mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .param("campaignId", dmCampaign.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Só o Mestre da campanha pode enviar imagens para ela."));

        verify(imageProcessingService, never()).process(any());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM media_assets WHERE campaign_id = ?",
                Integer.class,
                dmCampaign.getId()
        );
        assertThat(count).isZero();
    }

    @Test
    @DisplayName("Upload com campaignId inexistente responde 404 e não chama ImageProcessingService")
    void uploadImage_unknownCampaignId_returns404() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "campaign.png", "image/png", createValidPngBytes()
        );

        mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .param("campaignId", UUID.randomUUID().toString())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Campanha não encontrada"));

        verify(imageProcessingService, never()).process(any());
    }

    @Test
    @DisplayName("Upload com campaignId malformado responde 400")
    void uploadImage_malformedCampaignId_returns400() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "campaign.png", "image/png", createValidPngBytes()
        );

        mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .param("campaignId", "abc")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isBadRequest());

        verify(imageProcessingService, never()).process(any());
    }

    @Test
    @DisplayName("Upload sem token responde 401 ou 403")
    void uploadImage_noToken_returnsUnauthorizedOrForbidden() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "campaign.png", "image/png", createValidPngBytes()
        );

        mockMvc.perform(multipart("/api/uploads/images")
                        .file(file))
                .andExpect(status().isForbidden());
    }
}
