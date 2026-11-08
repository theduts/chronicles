package com.chronicles.scheduler;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.MediaReferenceChecker;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.MediaUploadAttemptRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Slf4j
@Component
public class MediaCleanupJob {

    public static final Duration ATTEMPT_RETENTION = Duration.ofHours(1);
    public static final Duration PENDING_RETENTION = Duration.ofHours(24);

    private final MediaUploadAttemptRepository mediaUploadAttemptRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final MediaAssetService mediaAssetService;
    private final MediaReferenceChecker mediaReferenceChecker;
    private final Clock clock;
    private final boolean pendingEnabled;

    public MediaCleanupJob(
            MediaUploadAttemptRepository mediaUploadAttemptRepository,
            MediaAssetRepository mediaAssetRepository,
            MediaAssetService mediaAssetService,
            MediaReferenceChecker mediaReferenceChecker,
            Clock clock,
            @Value("${media.cleanup.pending-enabled:false}") boolean pendingEnabled
    ) {
        this.mediaUploadAttemptRepository = mediaUploadAttemptRepository;
        this.mediaAssetRepository = mediaAssetRepository;
        this.mediaAssetService = mediaAssetService;
        this.mediaReferenceChecker = mediaReferenceChecker;
        this.clock = clock;
        this.pendingEnabled = pendingEnabled;
    }

    // Sem @Transactional: cada exclusão roda na transação própria de deleteAssetAndObject,
    // então uma falha isolada não desfaz as demais nem a limpeza das tentativas.
    @Scheduled(cron = "0 15 3 * * *")
    public void cleanup() {
        Instant now = clock.instant();

        long attemptsRemoved = mediaUploadAttemptRepository.deleteByCreatedAtBefore(now.minus(ATTEMPT_RETENTION));

        long pendingAssetsRemoved = 0;
        if (pendingEnabled) {
            List<MediaAsset> stalePending = mediaAssetRepository.findByStatusAndCreatedAtBefore(
                    MediaAssetStatus.PENDING, now.minus(PENDING_RETENTION)
            );
            for (MediaAsset asset : stalePending) {
                try {
                    // Nada confirma um asset ainda; sem esta checagem a limpeza apagaria imagens em uso.
                    // Se o verificador falhar, o asset é tratado como referenciado e fica.
                    if (mediaReferenceChecker.isReferenced(asset.getStorageKey())) {
                        continue;
                    }
                    mediaAssetService.deleteAssetAndObject(asset);
                    pendingAssetsRemoved++;
                } catch (Exception e) {
                    log.warn("Falha ao remover asset pendente para chave {}", asset.getStorageKey(), e);
                }
            }
        }

        log.info("Limpeza de mídia concluída: {} tentativas de envio e {} imagens enviadas e nunca usadas removidas (pendentes ligado: {})",
                attemptsRemoved, pendingAssetsRemoved, pendingEnabled);
    }
}
