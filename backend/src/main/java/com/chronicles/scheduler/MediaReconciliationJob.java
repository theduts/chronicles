package com.chronicles.scheduler;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.MediaReferenceChecker;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.service.FileStorageService;
import com.chronicles.service.StoredObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.chronicles.media.MediaAssetService.STORAGE_KEY_PATTERN;

@Slf4j
@Component
public class MediaReconciliationJob {

    public static final Duration GRACE = Duration.ofHours(24);
    public static final int MIN_OLD_ASSETS_FOR_RATIO_CHECK = 5;
    public static final double MAX_MISSING_RATIO = 0.5;
    public static final int MAX_ORPHAN_DELETION_LIMIT = 50;

    private final FileStorageService fileStorageService;
    private final MediaAssetRepository mediaAssetRepository;
    private final MediaAssetService mediaAssetService;
    private final MediaReferenceChecker mediaReferenceChecker;
    private final Clock clock;
    private final boolean unreferencedEnabled;
    private final boolean orphanObjectsEnabled;

    @Autowired
    public MediaReconciliationJob(
            FileStorageService fileStorageService,
            MediaAssetRepository mediaAssetRepository,
            MediaAssetService mediaAssetService,
            MediaReferenceChecker mediaReferenceChecker,
            Clock clock,
            @Value("${media.cleanup.unreferenced-enabled:false}") boolean unreferencedEnabled,
            @Value("${media.cleanup.orphan-objects-enabled:false}") boolean orphanObjectsEnabled
    ) {
        this.fileStorageService = fileStorageService;
        this.mediaAssetRepository = mediaAssetRepository;
        this.mediaAssetService = mediaAssetService;
        this.mediaReferenceChecker = mediaReferenceChecker;
        this.clock = clock;
        this.unreferencedEnabled = unreferencedEnabled;
        this.orphanObjectsEnabled = orphanObjectsEnabled;
    }

    public MediaReconciliationJob(
            FileStorageService fileStorageService,
            MediaAssetRepository mediaAssetRepository,
            MediaAssetService mediaAssetService,
            MediaReferenceChecker mediaReferenceChecker,
            Clock clock,
            boolean unreferencedEnabled
    ) {
        this(fileStorageService, mediaAssetRepository, mediaAssetService, mediaReferenceChecker, clock, unreferencedEnabled, false);
    }

    @Scheduled(cron = "0 30 3 * * SUN")
    public void reconcile() {
        Instant now = clock.instant();
        Instant cutoff = now.minus(GRACE);

        List<StoredObject> objects = fileStorageService.list();
        List<String> allKeys = mediaAssetRepository.findAllStorageKeys();
        Set<String> knownKeySet = new HashSet<>(allKeys);
        Set<String> objectKeySet = objects.stream()
                .map(StoredObject::key)
                .collect(Collectors.toSet());

        List<MediaAsset> oldAssets = mediaAssetRepository.findByCreatedAtBefore(cutoff);

        long standardObjectCount = objects.stream()
                .filter(obj -> STORAGE_KEY_PATTERN.matcher(obj.key()).matches())
                .count();

        // Safeguard 1: abort if storage returned empty but database has any assets.
        // Prevents accidental mass deletion if bucket listing is empty due to configuration or network errors.
        if (objects.isEmpty() && !allKeys.isEmpty()) {
            log.warn("Listagem de objetos no storage retornou vazio mas existem {} assets no banco. Abortando reconciliação por segurança.", allKeys.size());
            return;
        }

        // Safeguard 1b: abort if database returned empty but storage has standard-pattern objects.
        // Prevents accidental deletion of bucket objects if DB connection/query returns an empty set.
        if (allKeys.isEmpty() && standardObjectCount > 0) {
            log.warn("Banco de dados não retornou nenhum storage key, mas existem {} objetos com padrão de mídia no storage. Possível falha de banco ou migração. Abortando reconciliação por segurança.", standardObjectCount);
            return;
        }

        long missingCount = oldAssets.stream()
                .filter(asset -> !objectKeySet.contains(asset.getStorageKey()))
                .count();

        // Safeguard 2: for small sets (< 5 old assets), require at least one old asset present in storage if any old assets exist.
        // If 100% of old assets are missing, abort to protect against pointing to a wrong bucket containing unrelated objects.
        if (!oldAssets.isEmpty() && oldAssets.size() < MIN_OLD_ASSETS_FOR_RATIO_CHECK && missingCount == oldAssets.size()) {
            log.warn("Nenhum dos {} assets antigos foi encontrado no storage. Possível bucket incorreto ou falha de sincronização. Execução de reconciliação abortada por segurança.", oldAssets.size());
            return;
        }

        // Safeguard 2b: abort if more than 50% of old assets are missing from storage (when at least 5 assets exist).
        if (oldAssets.size() >= MIN_OLD_ASSETS_FOR_RATIO_CHECK && missingCount > (oldAssets.size() * MAX_MISSING_RATIO)) {
            log.warn("Mais de 50% dos assets antigos ({}/{}) estão ausentes no storage. Possível falha de listagem. Execução de reconciliação abortada por segurança.", missingCount, oldAssets.size());
            return;
        }

        long ignoredNonStandard = objects.stream()
                .filter(obj -> !STORAGE_KEY_PATTERN.matcher(obj.key()).matches())
                .count();
        long orphanedObjectsRemoved = 0;

        if (orphanObjectsEnabled) {
            List<StoredObject> candidateOrphans = objects.stream()
                    .filter(obj -> STORAGE_KEY_PATTERN.matcher(obj.key()).matches())
                    .filter(obj -> !knownKeySet.contains(obj.key()))
                    .filter(obj -> obj.lastModified() != null && obj.lastModified().isBefore(cutoff))
                    .toList();

            boolean excessiveOrphans = false;
            if (standardObjectCount >= MIN_OLD_ASSETS_FOR_RATIO_CHECK && candidateOrphans.size() > (standardObjectCount * MAX_MISSING_RATIO)) {
                log.error("Candidatos a órfãos ({}/{}) excedem a proporção limite de {} dos objetos padrão no storage. Possível banco incorreto ou desatualizado. Abortando remoção de órfãos.",
                        candidateOrphans.size(), standardObjectCount, MAX_MISSING_RATIO);
                excessiveOrphans = true;
            } else if (candidateOrphans.size() > MAX_ORPHAN_DELETION_LIMIT) {
                log.error("Candidatos a órfãos ({}) excedem o limite absoluto por execução ({}). Abortando remoção de órfãos por segurança.",
                        candidateOrphans.size(), MAX_ORPHAN_DELETION_LIMIT);
                excessiveOrphans = true;
            }

            if (!excessiveOrphans) {
                for (StoredObject obj : candidateOrphans) {
                    try {
                        // Falha do verificador conta como "referenciado": não remove e segue para o próximo.
                        if (!mediaReferenceChecker.isReferenced(obj.key())) {
                            fileStorageService.remove(obj.key());
                            orphanedObjectsRemoved++;
                        }
                    } catch (Exception e) {
                        log.warn("Falha ao remover objeto órfão {} do armazenamento; prosseguindo reconciliação", obj.key(), e);
                    }
                }
            }
        }

        long staleRowsWithoutFileRemoved = 0;
        long unreferencedConfirmedRemoved = 0;

        for (MediaAsset asset : oldAssets) {
            boolean objectPresent = objectKeySet.contains(asset.getStorageKey());
            if (!objectPresent) {
                try {
                    mediaAssetService.deleteRowOnly(asset.getId());
                    staleRowsWithoutFileRemoved++;
                } catch (Exception e) {
                    log.warn("Falha ao remover linha sem arquivo para chave {}", asset.getStorageKey(), e);
                }
            } else if (unreferencedEnabled && asset.getStatus() == MediaAssetStatus.CONFIRMED) {
                try {
                    // Falha do verificador conta como "referenciado": não remove e segue para o próximo.
                    if (!mediaReferenceChecker.isReferenced(asset.getStorageKey())) {
                        mediaAssetService.deleteAssetAndObject(asset);
                        unreferencedConfirmedRemoved++;
                    }
                } catch (Exception e) {
                    log.warn("Falha ao remover asset confirmado sem referência para chave {}", asset.getStorageKey(), e);
                }
            }
        }

        log.info("Reconciliação de mídia concluída: {} objetos sem registro removidos, {} registros sem arquivo removidos, {} imagens confirmadas sem uso removidas, {} objetos fora do padrão ignorados",
                orphanedObjectsRemoved, staleRowsWithoutFileRemoved, unreferencedConfirmedRemoved, ignoredNonStandard);
    }
}
