package com.chronicles.scheduler;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.ProcessedImage;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.MediaUploadAttemptRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.service.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@SpringBootTest
class MediaCleanupJobTest {

    @Autowired
    private MediaCleanupJob defaultJob;

    @MockBean
    private FileStorageService fileStorageService;

    @Autowired
    private MediaUploadAttemptRepository mediaUploadAttemptRepository;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private MediaAssetService mediaAssetService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private User testUser;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        testUser = userRepository.save(User.builder()
                .username("cleanuser_" + unique)
                .email("cleanuser_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
    }

    @AfterEach
    void tearDown() {
        if (testUser != null) {
            jdbcTemplate.update("DELETE FROM campaign_lore WHERE campaign_id IN (SELECT id FROM campaigns WHERE dm_id = ?)", testUser.getId());
            jdbcTemplate.update("DELETE FROM campaigns WHERE dm_id = ?", testUser.getId());
            jdbcTemplate.update("DELETE FROM media_upload_attempts WHERE user_id = ?", testUser.getId());
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", testUser.getId());
            userRepository.deleteById(testUser.getId());
        }
    }

    private ProcessedImage dummyImage(int sizeBytes) {
        return new ProcessedImage(new byte[sizeBytes], "image/png", "png", 10, 10);
    }

    @Test
    @DisplayName("Com pending-enabled=false explícito: remove tentativas com mais de 1h, mantém com menos de 1h e mantém asset PENDING de 25h sem chamar storage")
    void cleanup_flagFalse_removesStaleAttemptsAndKeepsStalePendingAssets() {
        Instant now = clock.instant();

        // Tentativas de upload: 61 min atrás (expirada) e 30 min atrás (recente)
        UUID staleAttemptId = UUID.randomUUID();
        UUID freshAttemptId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO media_upload_attempts (id, user_id, created_at) VALUES (?, ?, ?)",
                staleAttemptId, testUser.getId(), Timestamp.from(now.minus(Duration.ofMinutes(61)))
        );
        jdbcTemplate.update(
                "INSERT INTO media_upload_attempts (id, user_id, created_at) VALUES (?, ?, ?)",
                freshAttemptId, testUser.getId(), Timestamp.from(now.minus(Duration.ofMinutes(30)))
        );

        // Asset PENDING com 25h
        MediaAsset stalePendingAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), stalePendingAsset.getId()
        );

        MediaCleanupJob jobWithPendingDisabled = new MediaCleanupJob(
                mediaUploadAttemptRepository,
                mediaAssetRepository,
                mediaAssetService,
                key -> false,
                clock,
                false
        );
        jobWithPendingDisabled.cleanup();

        assertThat(mediaUploadAttemptRepository.findById(staleAttemptId)).isEmpty();
        assertThat(mediaUploadAttemptRepository.findById(freshAttemptId)).isPresent();
        assertThat(mediaAssetRepository.findById(stalePendingAsset.getId())).isPresent();
        verify(fileStorageService, never()).remove(any());
    }

    @Test
    @DisplayName("defaultJob (pending-enabled=true por padrão): remove PENDING >24h sem referência, mantém PENDING >24h referenciado por campaign_lore, mantém PENDING 23h e mantém CONFIRMED")
    void cleanup_defaultJob_enabledByDefault_usesRealChecker() {
        Instant now = clock.instant();

        // Campanha para vincular lore
        UUID campaignId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO campaigns (id, dm_id, name, invite_code) VALUES (?, ?, 'Camp Lore Clean', ?)",
                campaignId, testUser.getId(), "INV_" + UUID.randomUUID().toString().substring(0, 6));

        // 1. Asset PENDING com 25h sem referência (deve ser removido)
        MediaAsset unreferencedStale = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), unreferencedStale.getId()
        );

        // 2. Asset PENDING com 25h referenciado por campaign_lore (deve ser mantido)
        MediaAsset referencedStale = mediaAssetService.reserve(testUser.getId(), campaignId, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), referencedStale.getId()
        );
        jdbcTemplate.update("INSERT INTO campaign_lore (id, campaign_id, title, category, image_url) VALUES (?, ?, 'Lore Ref', 'CONTO', ?)",
                UUID.randomUUID(), campaignId, referencedStale.getStorageKey());

        // 3. Asset PENDING recente (23h) (deve ser mantido)
        MediaAsset freshPending = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(23))), freshPending.getId()
        );

        // 4. Asset CONFIRMED antigo (deve ser mantido)
        MediaAsset confirmed = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET status = 'CONFIRMED', created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofDays(30))), confirmed.getId()
        );

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> defaultJob.cleanup());

        assertThat(mediaAssetRepository.findById(unreferencedStale.getId())).isEmpty();
        assertThat(mediaAssetRepository.findById(referencedStale.getId())).isPresent();
        assertThat(mediaAssetRepository.findById(freshPending.getId())).isPresent();
        assertThat(mediaAssetRepository.findById(confirmed.getId())).isPresent();

        verify(fileStorageService, times(1)).remove(unreferencedStale.getStorageKey());
        verify(fileStorageService, never()).remove(referencedStale.getStorageKey());
        verify(fileStorageService, never()).remove(freshPending.getStorageKey());
        verify(fileStorageService, never()).remove(confirmed.getStorageKey());
    }

    @Test
    @DisplayName("Com pending-enabled=true: remove PENDING com mais de 24h (banco e storage), mantém PENDING de 23h e mantém CONFIRMED antigo")
    void cleanup_flagTrue_removesStalePendingAssetsAndKeepsFreshAndConfirmed() {
        Instant now = clock.instant();

        MediaCleanupJob jobWithPendingEnabled = new MediaCleanupJob(
                mediaUploadAttemptRepository,
                mediaAssetRepository,
                mediaAssetService,
                key -> false,
                clock,
                true
        );

        // Asset PENDING com 25h (deve ser removido)
        MediaAsset stalePendingAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), stalePendingAsset.getId()
        );

        // Asset PENDING com 23h (deve ser mantido)
        MediaAsset freshPendingAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(23))), freshPendingAsset.getId()
        );

        // Asset CONFIRMED com 30 dias (deve ser mantido)
        MediaAsset confirmedAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET status = 'CONFIRMED', created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofDays(30))), confirmedAsset.getId()
        );

        // Executa dentro de uma transação para que os pós-commit do Spring disparem
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> jobWithPendingEnabled.cleanup());

        assertThat(mediaAssetRepository.findById(stalePendingAsset.getId())).isEmpty();
        assertThat(mediaAssetRepository.findById(freshPendingAsset.getId())).isPresent();
        assertThat(mediaAssetRepository.findById(confirmedAsset.getId())).isPresent();

        verify(fileStorageService, times(1)).remove(stalePendingAsset.getStorageKey());
        verify(fileStorageService, never()).remove(freshPendingAsset.getStorageKey());
        verify(fileStorageService, never()).remove(confirmedAsset.getStorageKey());
    }

    @Test
    @DisplayName("Com pending-enabled=true: não remove PENDING antigo que o verificador de referências marca como em uso")
    void cleanup_flagTrue_keepsStalePendingAssetWhenReferenced() {
        Instant now = clock.instant();

        MediaCleanupJob job = new MediaCleanupJob(
                mediaUploadAttemptRepository,
                mediaAssetRepository,
                mediaAssetService,
                key -> true,
                clock,
                true
        );

        MediaAsset stalePendingAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), stalePendingAsset.getId()
        );

        job.cleanup();

        assertThat(mediaAssetRepository.findById(stalePendingAsset.getId())).isPresent();
        verify(fileStorageService, never()).remove(any());
    }

    @Test
    @DisplayName("Com pending-enabled=true: falha ao remover um asset não impede a remoção dos demais")
    void cleanup_flagTrue_continuesAfterSingleDeletionFailure() {
        Instant now = clock.instant();

        MediaAssetService failingFirst = mock(MediaAssetService.class);
        MediaAsset first = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        MediaAsset second = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        for (MediaAsset a : new MediaAsset[]{first, second}) {
            jdbcTemplate.update(
                    "UPDATE media_assets SET created_at = ? WHERE id = ?",
                    Timestamp.from(now.minus(Duration.ofHours(25))), a.getId()
            );
        }
        doAnswer(invocation -> {
            MediaAsset target = invocation.getArgument(0);
            if (target.getId().equals(first.getId())) {
                throw new IllegalStateException("falha simulada");
            }
            mediaAssetService.deleteAssetAndObject(target);
            return null;
        }).when(failingFirst).deleteAssetAndObject(any());

        MediaCleanupJob job = new MediaCleanupJob(
                mediaUploadAttemptRepository,
                mediaAssetRepository,
                failingFirst,
                key -> false,
                clock,
                true
        );

        job.cleanup();

        assertThat(mediaAssetRepository.findById(first.getId())).isPresent();
        assertThat(mediaAssetRepository.findById(second.getId())).isEmpty();
    }

    @Test
    @DisplayName("Com pending-enabled=true: exceção do verificador de referências não aborta a limpeza e o asset afetado é mantido")
    void cleanup_flagTrue_checkerFailureKeepsAssetAndContinuesWithTheRest() {
        Instant now = clock.instant();

        MediaAsset first = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        MediaAsset second = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        for (MediaAsset a : new MediaAsset[]{first, second}) {
            jdbcTemplate.update(
                    "UPDATE media_assets SET created_at = ? WHERE id = ?",
                    Timestamp.from(now.minus(Duration.ofHours(25))), a.getId()
            );
        }

        MediaCleanupJob job = new MediaCleanupJob(
                mediaUploadAttemptRepository,
                mediaAssetRepository,
                mediaAssetService,
                key -> {
                    if (key.equals(first.getStorageKey())) {
                        throw new IllegalStateException("verificador indisponível");
                    }
                    return false;
                },
                clock,
                true
        );

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> job.cleanup());

        assertThat(mediaAssetRepository.findById(first.getId())).isPresent();
        assertThat(mediaAssetRepository.findById(second.getId())).isEmpty();
        verify(fileStorageService, never()).remove(first.getStorageKey());
        verify(fileStorageService, times(1)).remove(second.getStorageKey());
    }
}
