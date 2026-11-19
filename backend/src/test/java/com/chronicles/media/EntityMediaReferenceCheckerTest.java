package com.chronicles.media;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.MediaUploadAttemptRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.scheduler.MediaCleanupJob;
import com.chronicles.service.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest
class EntityMediaReferenceCheckerTest {

    @Autowired
    private EntityMediaReferenceChecker entityMediaReferenceChecker;

    @Autowired
    private ImageReferenceRegistry imageReferenceRegistry;

    @Autowired
    private ApplicationContext applicationContext;

    @MockBean
    private FileStorageService fileStorageService;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private MediaUploadAttemptRepository mediaUploadAttemptRepository;

    @Autowired
    private MediaAssetService mediaAssetService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    private User testUser;
    private UUID campaignId;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        testUser = userRepository.save(User.builder()
                .username("refchecker_" + unique)
                .email("refchecker_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());

        campaignId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO campaigns (id, dm_id, name, invite_code, is_active) VALUES (?, ?, ?, ?, true)",
                campaignId, testUser.getId(), "Campanha Teste " + unique, unique.toUpperCase()
        );
    }

    @AfterEach
    void tearDown() {
        if (campaignId != null) {
            jdbcTemplate.update("DELETE FROM campaign_chronicles WHERE campaign_id = ?", campaignId);
            jdbcTemplate.update("DELETE FROM campaign_lore WHERE campaign_id = ?", campaignId);
            jdbcTemplate.update("DELETE FROM campaign_npcs WHERE campaign_id = ?", campaignId);
            jdbcTemplate.update("DELETE FROM campaigns WHERE id = ?", campaignId);
        }
        if (testUser != null) {
            jdbcTemplate.update("DELETE FROM characters WHERE user_id = ?", testUser.getId());
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", testUser.getId());
            jdbcTemplate.update("DELETE FROM media_upload_attempts WHERE user_id = ?", testUser.getId());
            userRepository.deleteById(testUser.getId());
        }
    }

    private ProcessedImage dummyImage(int size) {
        try {
            BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", baos);
            byte[] bytes = baos.toByteArray();
            return new ProcessedImage(bytes, "image/png", "png", 10, 10);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    @DisplayName("Apenas um bean MediaReferenceChecker registrado no contexto do Spring")
    void contextContainsSingleMediaReferenceCheckerBean() {
        Map<String, MediaReferenceChecker> checkers = applicationContext.getBeansOfType(MediaReferenceChecker.class);
        assertThat(checkers).hasSize(1);
        assertThat(checkers.values().iterator().next()).isInstanceOf(EntityMediaReferenceChecker.class);
    }

    @Test
    @DisplayName("isReferenced retorna false imediatamente para chaves nulas ou em branco")
    void isReferenced_nullOrBlank_returnsFalseWithoutQuerying() {
        assertThat(entityMediaReferenceChecker.isReferenced(null)).isFalse();
        assertThat(entityMediaReferenceChecker.isReferenced("")).isFalse();
        assertThat(entityMediaReferenceChecker.isReferenced("   ")).isFalse();
    }

    @Test
    @DisplayName("isReferenced retorna false para chave que não está presente em nenhuma entidade")
    void isReferenced_unusedKey_returnsFalse() {
        String key = UUID.randomUUID() + ".png";
        assertThat(entityMediaReferenceChecker.isReferenced(key)).isFalse();
    }

    @Test
    @DisplayName("isReferenced retorna true para cada uma das cinco colunas oficiais de imagem")
    void isReferenced_eachOfFiveColumns_returnsTrue() {
        // 1. characters.portrait_url
        String charKey = UUID.randomUUID() + ".png";
        UUID charId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO characters (id, user_id, campaign_id, name, portrait_url, current_level, xp, is_pending_review, sheet) " +
                        "VALUES (?, ?, ?, ?, ?, 1, 0, false, '{}'::jsonb)",
                charId, testUser.getId(), campaignId, "Herói Teste", charKey
        );
        assertThat(entityMediaReferenceChecker.isReferenced(charKey)).isTrue();

        // 2. campaign_npcs.portrait_url
        String npcKey = UUID.randomUUID() + ".png";
        UUID npcId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO campaign_npcs (id, campaign_id, name, portrait_url, is_persona) VALUES (?, ?, ?, ?, false)",
                npcId, campaignId, "NPC Teste", npcKey
        );
        assertThat(entityMediaReferenceChecker.isReferenced(npcKey)).isTrue();

        // 3. campaign_lore.image_url
        String loreKey = UUID.randomUUID() + ".png";
        UUID loreId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO campaign_lore (id, campaign_id, category, title, image_url, is_visible, data) VALUES (?, ?, 'galeria', ?, ?, true, '{}'::jsonb)",
                loreId, campaignId, "Lore Teste", loreKey
        );
        assertThat(entityMediaReferenceChecker.isReferenced(loreKey)).isTrue();

        // 4. campaign_chronicles.illustration_url
        String chronicleKey = UUID.randomUUID() + ".png";
        UUID chronicleId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO campaign_chronicles (id, campaign_id, author_id, session_number, title, narrative, illustration_url) " +
                        "VALUES (?, ?, ?, 1, 'Sessão 1', 'Narrativa da sessão...', ?)",
                chronicleId, campaignId, testUser.getId(), chronicleKey
        );
        assertThat(entityMediaReferenceChecker.isReferenced(chronicleKey)).isTrue();

        // 5. campaigns.illustration_url
        String campKey = UUID.randomUUID() + ".png";
        jdbcTemplate.update("UPDATE campaigns SET illustration_url = ? WHERE id = ?", campKey, campaignId);
        assertThat(entityMediaReferenceChecker.isReferenced(campKey)).isTrue();
    }

    @Test
    @DisplayName("Erros de banco de dados propagam como exceção em isReferenced sem serem capturados")
    void isReferenced_databaseErrorPropagatesException() {
        JdbcTemplate mockJdbc = mock(JdbcTemplate.class);
        when(mockJdbc.queryForObject(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq(Boolean.class),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new DataAccessException("Simulated database failure") {});

        ImageReferenceRegistry registryWithMock = new ImageReferenceRegistry(mockJdbc);
        EntityMediaReferenceChecker checkerWithMock = new EntityMediaReferenceChecker(registryWithMock);

        assertThatThrownBy(() -> checkerWithMock.isReferenced(UUID.randomUUID() + ".png"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Simulated database failure");
    }

    @Test
    @DisplayName("lockReferences e clear operam sobre as colunas das entidades")
    void lockReferencesAndClear_operateCorrectly() {
        String key = UUID.randomUUID() + ".png";
        UUID npcId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO campaign_npcs (id, campaign_id, name, portrait_url, is_persona) VALUES (?, ?, ?, ?, false)",
                npcId, campaignId, "NPC Com Retrato", key
        );

        List<ImageReference> refs = imageReferenceRegistry.lockReferences(key);
        assertThat(refs).hasSize(1);
        ImageReference ref = refs.get(0);
        assertThat(ref.entity()).isEqualTo("npc");
        assertThat(ref.entityId()).isEqualTo(npcId);
        assertThat(ref.campaignId()).isEqualTo(campaignId);

        int cleared = imageReferenceRegistry.clear(ref, key);
        assertThat(cleared).isEqualTo(1);

        String currentPortrait = jdbcTemplate.queryForObject(
                "SELECT portrait_url FROM campaign_npcs WHERE id = ?", String.class, npcId
        );
        assertThat(currentPortrait).isNull();
        assertThat(entityMediaReferenceChecker.isReferenced(key)).isFalse();
    }

    @Test
    @DisplayName("MediaCleanupJob com pendingEnabled=true: mantém asset PENDING antigo referenciado por NPC e remove o não referenciado")
    void cleanupJob_keepsPendingReferencedAsset_andDeletesUnreferenced() {
        Instant now = clock.instant();

        // 1. Asset PENDING antigo referenciado por campaign_npcs.portrait_url
        MediaAsset referencedAsset = mediaAssetService.reserve(testUser.getId(), campaignId, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), referencedAsset.getId()
        );
        UUID npcId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO campaign_npcs (id, campaign_id, name, portrait_url, is_persona) VALUES (?, ?, ?, ?, false)",
                npcId, campaignId, "NPC Com Asset", referencedAsset.getStorageKey()
        );

        // 2. Asset PENDING antigo NÃO referenciado
        MediaAsset unreferencedAsset = mediaAssetService.reserve(testUser.getId(), campaignId, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), unreferencedAsset.getId()
        );

        // Instancia o job com pendingEnabled = true e o verificador real
        MediaCleanupJob activeCleanupJob = new MediaCleanupJob(
                mediaUploadAttemptRepository,
                mediaAssetRepository,
                mediaAssetService,
                entityMediaReferenceChecker,
                clock,
                true
        );

        activeCleanupJob.cleanup();

        // Asset referenciado permanece
        assertThat(mediaAssetRepository.findById(referencedAsset.getId())).isPresent();

        // Asset não referenciado é excluído
        assertThat(mediaAssetRepository.findById(unreferencedAsset.getId())).isEmpty();
    }
}
