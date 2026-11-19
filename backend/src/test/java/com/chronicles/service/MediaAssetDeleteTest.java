package com.chronicles.service;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.ProcessedImage;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "media.quota.personal-bytes=2500",
        "media.quota.campaign-bytes=4000"
})
class MediaAssetDeleteTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private FileStorageService fileStorageService;

    @Autowired
    private MediaAssetService mediaAssetService;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User owner;
    private User otherUser;
    private String ownerToken;
    private String otherToken;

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
    }

    @AfterEach
    void tearDown() {
        if (owner != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", owner.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", owner.getId());
        }
        if (otherUser != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", otherUser.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", otherUser.getId());
        }
    }

    private ProcessedImage dummyImage(int sizeBytes) {
        return new ProcessedImage(new byte[sizeBytes], "image/png", "png", 10, 10);
    }

    @Test
    @DisplayName("Dono apaga asset: 204 No Content, linha removida e storage.remove chamado após commit")
    void delete_ownerCanDelete_returns204AndRemovesObject() throws Exception {
        MediaAsset asset = mediaAssetService.reserve(owner.getId(), null, dummyImage(500));
        String key = asset.getStorageKey();

        mockMvc.perform(delete("/api/uploads/images/{key}", key)
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());

        Optional<MediaAsset> afterDelete = mediaAssetRepository.findByStorageKey(key);
        assertThat(afterDelete).isEmpty();

        verify(fileStorageService, times(1)).remove(key);
    }

    @Test
    @DisplayName("Apagar asset libera a cota imediatamente para novos uploads")
    void delete_freesQuotaImmediately() throws Exception {
        // Enche a cota pessoal (2500 bytes)
        MediaAsset asset = mediaAssetService.reserve(owner.getId(), null, dummyImage(2500));
        String key = asset.getStorageKey();

        // Cota cheia: próxima tentativa de 2500 falha
        mockMvc.perform(delete("/api/uploads/images/{key}", key)
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());

        // Agora a cota está livre novamente
        MediaAsset nextAsset = mediaAssetService.reserve(owner.getId(), null, dummyImage(2500));
        assertThat(nextAsset).isNotNull();
    }

    @Test
    @DisplayName("Asset de outro usuário, inexistente ou chave malformada responde 404 sem chamar storage")
    void delete_foreignOrUnknownOrMalformedKey_returns404() throws Exception {
        MediaAsset asset = mediaAssetService.reserve(owner.getId(), null, dummyImage(500));
        String key = asset.getStorageKey();

        // Outro usuário tenta apagar
        mockMvc.perform(delete("/api/uploads/images/{key}", key)
                        .header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Imagem não encontrada"));

        // Chave inexistente com formato válido
        mockMvc.perform(delete("/api/uploads/images/{key}", UUID.randomUUID() + ".png")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Imagem não encontrada"));

        // Chave malformada no endpoint HTTP (fora do padrão UUID.(png|jpg))
        mockMvc.perform(delete("/api/uploads/images/{key}", "malformed-key.png")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Imagem não encontrada"));

        // Chave com path traversal rejeitada pelo MediaAssetService
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> mediaAssetService.delete("../x.png", owner))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .satisfies(ex -> {
                    org.springframework.web.server.ResponseStatusException rse = (org.springframework.web.server.ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND);
                    assertThat(rse.getReason()).isEqualTo("Imagem não encontrada");
                });

        verify(fileStorageService, never()).remove(any());

        // Asset original do dono continua intacto
        assertThat(mediaAssetRepository.findByStorageKey(key)).isPresent();
    }

    @Test
    @DisplayName("Quando storage.remove lança exceção após commit, resposta ainda é 204 e linha fica apagada")
    void delete_storageThrowsAfterCommit_returns204AndRowRemainsDeleted() throws Exception {
        MediaAsset asset = mediaAssetService.reserve(owner.getId(), null, dummyImage(500));
        String key = asset.getStorageKey();

        doThrow(new RuntimeException("MinIO offline")).when(fileStorageService).remove(key);

        mockMvc.perform(delete("/api/uploads/images/{key}", key)
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());

        Optional<MediaAsset> afterDelete = mediaAssetRepository.findByStorageKey(key);
        assertThat(afterDelete).isEmpty();

        verify(fileStorageService, times(1)).remove(key);
    }

    @Test
    @DisplayName("Dono tenta apagar asset CONFIRMED: 409 Conflict 'Esta imagem está em uso...', linha mantida e storage.remove nunca chamado")
    void delete_confirmedAsset_returns409AndKeepsRow() throws Exception {
        MediaAsset asset = mediaAssetService.reserve(owner.getId(), null, dummyImage(500));
        asset.setStatus(com.chronicles.domain.MediaAssetStatus.CONFIRMED);
        mediaAssetRepository.save(asset);
        String key = asset.getStorageKey();

        mockMvc.perform(delete("/api/uploads/images/{key}", key)
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Esta imagem está em uso. Remova-a na tela onde ela aparece."));

        Optional<MediaAsset> afterDelete = mediaAssetRepository.findByStorageKey(key);
        assertThat(afterDelete).isPresent();
        verify(fileStorageService, never()).remove(key);
    }
}
