package com.chronicles.scheduler;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.MediaReferenceChecker;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.service.FileStorageService;
import com.chronicles.service.StoredObject;
import lombok.extern.slf4j.Slf4j;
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

    private final FileStorageService fileStorageService;
    private final MediaAssetRepository mediaAssetRepository;
    private final MediaAssetService mediaAssetService;
    private final MediaReferenceChecker mediaReferenceChecker;
    private final Clock clock;
    private final boolean unreferencedEnabled;

    public MediaReconciliationJob(
            FileStorageService fileStorageService,
            MediaAssetRepository mediaAssetRepository,
            MediaAssetService mediaAssetService,
            MediaReferenceChecker mediaReferenceChecker,
            Clock clock,
            @Value("${media.cleanup.unreferenced-enabled:false}") boolean unreferencedEnabled
    ) {
        this.fileStorageService = fileStorageService;
        this.mediaAssetRepository = mediaAssetRepository;
        this.mediaAssetService = mediaAssetService;
        this.mediaReferenceChecker = mediaReferenceChecker;
        this.clock = clock;
        this.unreferencedEnabled = unreferencedEnabled;
    }

    @Scheduled(cron = "0 30 3 * * SUN")
    public void reconcile() {
        Instant now = clock.instant();
        Instant cutoff = now.minus(GRACE);

        List<StoredObject> objects = fileStorageService.list();
        List<String> allKeys = mediaAssetRepository.findAllStorageKeys();
        Set<String> knownKeySet = new HashSet<>(allKeys);

        long ignoredNonStandard = 0;
        long orphanedObjectsRemoved = 0;

        for (StoredObject obj : objects) {
            if (!STORAGE_KEY_PATTERN.matcher(obj.key()).matches()) {
                ignoredNonStandard++;
                continue;
            }

            if (!knownKeySet.contains(obj.key())) {
                if (obj.lastModified() != null && obj.lastModified().isBefore(cutoff)) {
                    try {
                        fileStorageService.remove(obj.key());
                        orphanedObjectsRemoved++;
                    } catch (Exception e) {
                        log.warn("Falha ao remover objeto órfão {} do armazenamento; prosseguindo reconciliação", obj.key(), e);
                    }
                }
            }
        }

        Set<String> objectKeySet = objects.stream()
                .map(StoredObject::key)
                .collect(Collectors.toSet());

        List<MediaAsset> oldAssets = mediaAssetRepository.findByCreatedAtBefore(cutoff);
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
                if (!mediaReferenceChecker.isReferenced(asset.getStorageKey())) {
                    try {
                        mediaAssetService.deleteAssetAndObject(asset);
                        unreferencedConfirmedRemoved++;
                    } catch (Exception e) {
                        log.warn("Falha ao remover asset confirmado sem referência para chave {}", asset.getStorageKey(), e);
                    }
                }
            }
        }

        log.info("Reconciliação de mídia concluída: {} objetos sem registro removidos, {} registros sem arquivo removidos, {} imagens confirmadas sem uso removidas, {} objetos fora do padrão ignorados",
                orphanedObjectsRemoved, staleRowsWithoutFileRemoved, unreferencedConfirmedRemoved, ignoredNonStandard);
    }
}
