package com.chronicles.scheduler;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.MediaReferenceChecker;
import com.chronicles.media.ProcessedImage;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.service.FileStorageService;
import com.chronicles.service.StoredObject;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@SpringBootTest
class MediaReconciliationJobTest {

    @Autowired
    private MediaReconciliationJob defaultJob;

    @MockBean
    private FileStorageService fileStorageService;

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
                .username("reconcile_" + unique)
                .email("reconcile_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
    }

    @AfterEach
    void tearDown() {
        if (testUser != null) {
            jdbcTemplate.update("DELETE FROM campaigns WHERE dm_id = ?", testUser.getId());
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", testUser.getId());
            userRepository.deleteById(testUser.getId());
        }
    }

    private ProcessedImage dummyImage(int sizeBytes) {
        return new ProcessedImage(new byte[sizeBytes], "image/png", "png", 10, 10);
    }

    @Test
    @DisplayName("defaultJob (unreferenced-enabled=true por padrão): remove CONFIRMED >24h sem referência e mantém CONFIRMED referenciado por campaigns.illustration_url")
    void reconcile_defaultJob_enabledByDefault_usesRealChecker() {
        Instant now = clock.instant();

        // 1. Asset CONFIRMED antigo sem referência (deve ser removido)
        MediaAsset unreferencedConfirmed = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET status = 'CONFIRMED', created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), unreferencedConfirmed.getId()
        );

        // 2. Asset CONFIRMED antigo referenciado por campaign (deve ser mantido)
        UUID campaignId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO campaigns (id, dm_id, name, invite_code) VALUES (?, ?, 'Camp Ref', ?)",
                campaignId, testUser.getId(), "INV_" + UUID.randomUUID().toString().substring(0, 6));

        MediaAsset referencedConfirmed = mediaAssetService.reserve(testUser.getId(), campaignId, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET status = 'CONFIRMED', created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), referencedConfirmed.getId()
        );
        jdbcTemplate.update("UPDATE campaigns SET illustration_url = ? WHERE id = ?",
                referencedConfirmed.getStorageKey(), campaignId);

        // Storage lista os dois objetos
        when(fileStorageService.list()).thenReturn(List.of(
                new StoredObject(unreferencedConfirmed.getStorageKey(), 100, now.minus(Duration.ofHours(25))),
                new StoredObject(referencedConfirmed.getStorageKey(), 100, now.minus(Duration.ofHours(25)))
        ));

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> defaultJob.reconcile());

        assertThat(mediaAssetRepository.findById(unreferencedConfirmed.getId())).isEmpty();
        assertThat(mediaAssetRepository.findById(referencedConfirmed.getId())).isPresent();
        verify(fileStorageService, times(1)).remove(unreferencedConfirmed.getStorageKey());
        verify(fileStorageService, never()).remove(referencedConfirmed.getStorageKey());
    }

    @Test
    @DisplayName("Asset CONFIRMED sem referência: mantido com flag false explícito; com flag true e checker negativo é removido; com checker positivo é mantido")
    void reconcile_confirmedUnreferencedAssets_controlledByFlagAndChecker() {
        Instant now = clock.instant();

        // 1. Com flag false explícito: asset CONFIRMED antigo sem referência é mantido
        MediaAsset confirmedAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET status = 'CONFIRMED', created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), confirmedAsset.getId()
        );
        StoredObject confirmedObj = new StoredObject(confirmedAsset.getStorageKey(), 100, now.minus(Duration.ofHours(25)));
        when(fileStorageService.list()).thenReturn(List.of(confirmedObj));

        MediaReconciliationJob jobWithFlagFalse = new MediaReconciliationJob(
                fileStorageService, mediaAssetRepository, mediaAssetService,
                key -> false, clock, false, false
        );
        jobWithFlagFalse.reconcile();
        assertThat(mediaAssetRepository.findById(confirmedAsset.getId())).isPresent();

        // 2. Com flag true e checker positivo: mantido pois checker retorna true
        MediaReferenceChecker mockPositiveChecker = mock(MediaReferenceChecker.class);
        when(mockPositiveChecker.isReferenced(confirmedAsset.getStorageKey())).thenReturn(true);
        MediaReconciliationJob jobWithPositiveChecker = new MediaReconciliationJob(
                fileStorageService, mediaAssetRepository, mediaAssetService,
                mockPositiveChecker, clock, true
        );
        jobWithPositiveChecker.reconcile();
        assertThat(mediaAssetRepository.findById(confirmedAsset.getId())).isPresent();

        // 3. Com flag true e checker retornando false (não referenciado): removido do banco e storage após commit
        MediaReferenceChecker mockChecker = mock(MediaReferenceChecker.class);
        when(mockChecker.isReferenced(confirmedAsset.getStorageKey())).thenReturn(false);

        MediaReconciliationJob jobWithMockChecker = new MediaReconciliationJob(
                fileStorageService, mediaAssetRepository, mediaAssetService,
                mockChecker, clock, true
        );

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> jobWithMockChecker.reconcile());

        assertThat(mediaAssetRepository.findById(confirmedAsset.getId())).isEmpty();
        verify(fileStorageService, times(1)).remove(confirmedAsset.getStorageKey());
    }

    @Test
    @DisplayName("Exceção ao remover um objeto órfão não interrompe a reconciliação dos demais")
    void reconcile_removeFailsForOneOrphan_continuesReconciliation() {
        Instant now = clock.instant();
        MediaAsset validAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), validAsset.getId()
        );
        StoredObject validObj = new StoredObject(validAsset.getStorageKey(), 100, now.minus(Duration.ofHours(25)));

        String failingKey = UUID.randomUUID() + ".png";
        String succeedingKey = UUID.randomUUID() + ".jpg";

        StoredObject failingOrphan = new StoredObject(failingKey, 1024, now.minus(Duration.ofHours(25)));
        StoredObject succeedingOrphan = new StoredObject(succeedingKey, 2048, now.minus(Duration.ofHours(25)));

        when(fileStorageService.list()).thenReturn(List.of(validObj, failingOrphan, succeedingOrphan));
        doThrow(new RuntimeException("S3 network glitch")).when(fileStorageService).remove(failingKey);

        MediaReferenceChecker mockChecker = mock(MediaReferenceChecker.class);
        when(mockChecker.isReferenced(anyString())).thenReturn(false);

        MediaReconciliationJob jobWithOrphanEnabled = new MediaReconciliationJob(
                fileStorageService, mediaAssetRepository, mediaAssetService,
                mockChecker, clock, false, true
        );
        jobWithOrphanEnabled.reconcile();

        verify(fileStorageService, times(1)).remove(failingKey);
        verify(fileStorageService, times(1)).remove(succeedingKey);
    }

    @Test
    @DisplayName("Salvaguarda 1b: Se banco de dados não contiver nenhum asset mas storage contiver objetos, aborta e não remove nenhum objeto")
    void reconcile_safeguard_abortsWhenDbEmptyWithObjectsInStorage() {
        Instant now = clock.instant();
        String orphanKey = UUID.randomUUID() + ".png";
        StoredObject orphan = new StoredObject(orphanKey, 1024, now.minus(Duration.ofHours(25)));

        when(fileStorageService.list()).thenReturn(List.of(orphan));

        MediaReferenceChecker mockChecker = mock(MediaReferenceChecker.class);
        when(mockChecker.isReferenced(anyString())).thenReturn(false);

        MediaReconciliationJob jobWithOrphanEnabled = new MediaReconciliationJob(
                fileStorageService, mediaAssetRepository, mediaAssetService,
                mockChecker, clock, false, true
        );
        jobWithOrphanEnabled.reconcile();

        // Safeguard 1b deve abortar antes do loop de órfãos e não chamar remove
        verify(fileStorageService, never()).remove(anyString());
    }

    @Test
    @DisplayName("Salvaguarda 2 para pequenas instalações: Se instalação tiver < 5 assets antigos e 0 deles estiverem no storage, aborta remoção")
    void reconcile_safeguard_abortsWhenSmallInstallationHasZeroOldAssetsInStorage() {
        Instant now = clock.instant();

        MediaAsset oldAsset1 = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), oldAsset1.getId()
        );

        MediaAsset oldAsset2 = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), oldAsset2.getId()
        );

        // Storage tem objetos não relacionados, mas nenhum dos 2 assets antigos
        when(fileStorageService.list()).thenReturn(List.of(
                new StoredObject("unrelated1.png", 100, now.minus(Duration.ofHours(25))),
                new StoredObject("unrelated2.png", 100, now.minus(Duration.ofHours(25)))
        ));

        defaultJob.reconcile();

        // Ambos os assets devem ser preservados devido à salvaguarda para pequenas instalações
        assertThat(mediaAssetRepository.findById(oldAsset1.getId())).isPresent();
        assertThat(mediaAssetRepository.findById(oldAsset2.getId())).isPresent();
    }

    @Test
    @DisplayName("WR-02: Se banco tiver apenas asset recente (<24h) mas storage tiver muitos órfãos antigos (>50%), aborta remoção de órfãos")
    void reconcile_orphanCap_abortsOrphanRemovalWhenCandidateOrphansExceedRatio() {
        Instant now = clock.instant();

        // 1 asset recente no banco (< 24h)
        MediaAsset freshAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));

        // 6 objetos padrão antigos no storage (> 24h), nenhum deles no banco
        List<StoredObject> storageObjects = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            storageObjects.add(new StoredObject(UUID.randomUUID() + ".png", 100, now.minus(Duration.ofHours(25))));
        }

        when(fileStorageService.list()).thenReturn(storageObjects);

        MediaReferenceChecker mockChecker = mock(MediaReferenceChecker.class);
        when(mockChecker.isReferenced(anyString())).thenReturn(false);

        MediaReconciliationJob jobWithOrphanEnabled = new MediaReconciliationJob(
                fileStorageService, mediaAssetRepository, mediaAssetService,
                mockChecker, clock, false, true
        );
        jobWithOrphanEnabled.reconcile();

        // Como candidatos a órfãos (6/6 = 100%) excedem MAX_MISSING_RATIO (50%), nenhum deve ser removido
        verify(fileStorageService, never()).remove(anyString());
    }

    @Test
    @DisplayName("WR-03: Salvaguarda 1b não aborta quando storage contém apenas chaves fora do padrão e banco não possui assets")
    void reconcile_safeguard1b_doesNotAbortWhenOnlyNonStandardObjectsInStorage() {
        Instant now = clock.instant();

        // Apenas objeto fora do padrão (ex: avatar.png legado)
        StoredObject nonStandard = new StoredObject("avatar.png", 1024, now.minus(Duration.ofHours(25)));
        when(fileStorageService.list()).thenReturn(List.of(nonStandard));

        MediaReferenceChecker mockChecker = mock(MediaReferenceChecker.class);
        when(mockChecker.isReferenced(anyString())).thenReturn(false);

        MediaReconciliationJob jobWithOrphanEnabled = new MediaReconciliationJob(
                fileStorageService, mediaAssetRepository, mediaAssetService,
                mockChecker, clock, false, true
        );
        jobWithOrphanEnabled.reconcile();

        // Objeto fora do padrão é apenas ignorado, sem erro de abort e sem chamar remove
        verify(fileStorageService, never()).remove(anyString());
    }

    @Test
    @DisplayName("IN-05: Salvaguarda 2 com orphan-enabled protege remoção de órfãos quando small-set falha")
    void reconcile_safeguardSmallSet_withOrphanEnabled_neverCallsRemove() {
        Instant now = clock.instant();

        MediaAsset oldAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), oldAsset.getId()
        );

        String orphanKey = UUID.randomUUID() + ".png";
        when(fileStorageService.list()).thenReturn(List.of(
                new StoredObject(orphanKey, 100, now.minus(Duration.ofHours(25)))
        ));

        MediaReferenceChecker mockChecker = mock(MediaReferenceChecker.class);
        when(mockChecker.isReferenced(anyString())).thenReturn(false);

        MediaReconciliationJob jobWithOrphanEnabled = new MediaReconciliationJob(
                fileStorageService, mediaAssetRepository, mediaAssetService,
                mockChecker, clock, false, true
        );
        jobWithOrphanEnabled.reconcile();

        // Aborta antes do loop de órfãos devido à Salvaguarda 2 (old asset ausente no storage)
        verify(fileStorageService, never()).remove(anyString());
        assertThat(mediaAssetRepository.findById(oldAsset.getId())).isPresent();
    }

    @Test
    @DisplayName("Exceção do verificador de referências em um objeto órfão o mantém e não interrompe os demais")
    void reconcile_checkerThrowsForOneOrphan_keepsItAndContinues() {
        Instant now = clock.instant();
        MediaAsset validAsset = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        jdbcTemplate.update(
                "UPDATE media_assets SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofHours(25))), validAsset.getId()
        );
        StoredObject validObj = new StoredObject(validAsset.getStorageKey(), 100, now.minus(Duration.ofHours(25)));

        String throwingKey = UUID.randomUUID() + ".png";
        String succeedingKey = UUID.randomUUID() + ".jpg";
        when(fileStorageService.list()).thenReturn(List.of(
                validObj,
                new StoredObject(throwingKey, 1024, now.minus(Duration.ofHours(25))),
                new StoredObject(succeedingKey, 2048, now.minus(Duration.ofHours(25)))
        ));

        MediaReferenceChecker mockChecker = mock(MediaReferenceChecker.class);
        when(mockChecker.isReferenced(throwingKey)).thenThrow(new IllegalStateException("verificador indisponível"));
        when(mockChecker.isReferenced(succeedingKey)).thenReturn(false);

        MediaReconciliationJob job = new MediaReconciliationJob(
                fileStorageService, mediaAssetRepository, mediaAssetService,
                mockChecker, clock, false, true
        );
        job.reconcile();

        verify(fileStorageService, never()).remove(throwingKey);
        verify(fileStorageService, times(1)).remove(succeedingKey);
    }

    @Test
    @DisplayName("Exceção do verificador de referências em um asset CONFIRMED o mantém e não interrompe os demais")
    void reconcile_checkerThrowsForOneConfirmedAsset_keepsItAndContinues() {
        Instant now = clock.instant();
        MediaAsset first = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        MediaAsset second = mediaAssetService.reserve(testUser.getId(), null, dummyImage(100));
        for (MediaAsset a : new MediaAsset[]{first, second}) {
            jdbcTemplate.update(
                    "UPDATE media_assets SET status = 'CONFIRMED', created_at = ? WHERE id = ?",
                    Timestamp.from(now.minus(Duration.ofHours(25))), a.getId()
            );
        }
        when(fileStorageService.list()).thenReturn(List.of(
                new StoredObject(first.getStorageKey(), 100, now.minus(Duration.ofHours(25))),
                new StoredObject(second.getStorageKey(), 100, now.minus(Duration.ofHours(25)))
        ));

        MediaReferenceChecker mockChecker = mock(MediaReferenceChecker.class);
        when(mockChecker.isReferenced(first.getStorageKey())).thenThrow(new IllegalStateException("verificador indisponível"));
        when(mockChecker.isReferenced(second.getStorageKey())).thenReturn(false);

        MediaReconciliationJob job = new MediaReconciliationJob(
                fileStorageService, mediaAssetRepository, mediaAssetService,
                mockChecker, clock, true
        );
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> job.reconcile());

        assertThat(mediaAssetRepository.findById(first.getId())).isPresent();
        assertThat(mediaAssetRepository.findById(second.getId())).isEmpty();
        verify(fileStorageService, never()).remove(first.getStorageKey());
        verify(fileStorageService, times(1)).remove(second.getStorageKey());
    }
}
