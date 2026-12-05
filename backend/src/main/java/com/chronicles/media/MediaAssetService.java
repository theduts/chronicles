package com.chronicles.media;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.domain.User;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaAssetService {

    public static final Pattern STORAGE_KEY_PATTERN =
            Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg)$");

    private static final BigDecimal BYTES_PER_MB = BigDecimal.valueOf(1_048_576L);
    private static final DecimalFormatSymbols PT_BR_SYMBOLS = DecimalFormatSymbols.getInstance(Locale.forLanguageTag("pt-BR"));

    private final MediaAssetRepository mediaAssetRepository;
    private final FileStorageService fileStorageService;
    private final Clock clock;

    @Value("${media.quota.personal-bytes:31457280}")
    private long personalQuotaBytes;

    @Value("${media.quota.campaign-bytes:104857600}")
    private long campaignQuotaBytes;

    @Transactional(readOnly = true)
    public void assertQuotaHasRoom(UUID ownerId, UUID campaignId) {
        String scopeLabel = campaignId != null ? "campanha" : "pessoal";
        long limit = campaignId != null ? campaignQuotaBytes : personalQuotaBytes;
        long used = campaignId != null
                ? mediaAssetRepository.sumCampaignBytes(campaignId)
                : mediaAssetRepository.sumPersonalBytes(ownerId);

        if (used >= limit) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, quotaMessage(scopeLabel, used, limit));
        }
    }

    @Transactional
    public MediaAsset reserve(UUID ownerId, UUID campaignId, ProcessedImage image) {
        String lockKey = campaignId != null
                ? "media-quota:campaign:" + campaignId
                : "media-quota:personal:" + ownerId;
        mediaAssetRepository.lockScope(lockKey);

        String scopeLabel = campaignId != null ? "campanha" : "pessoal";
        long limit = campaignId != null ? campaignQuotaBytes : personalQuotaBytes;
        long used = campaignId != null
                ? mediaAssetRepository.sumCampaignBytes(campaignId)
                : mediaAssetRepository.sumPersonalBytes(ownerId);

        long newSize = image.bytes().length;
        if (used + newSize > limit) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, quotaMessage(scopeLabel, used, limit));
        }

        String storageKey = UUID.randomUUID() + "." + image.extension();
        MediaAsset asset = MediaAsset.builder()
                .storageKey(storageKey)
                .ownerId(ownerId)
                .campaignId(campaignId)
                .contentType(image.contentType())
                .sizeBytes(newSize)
                .width(image.width())
                .height(image.height())
                .status(MediaAssetStatus.PENDING)
                .createdAt(clock.instant())
                .build();
        return mediaAssetRepository.save(asset);
    }

    public static String quotaMessage(String scopeLabel, long usedBytes, long limitBytes) {
        BigDecimal usedMb = BigDecimal.valueOf(usedBytes)
                .divide(BYTES_PER_MB, 1, RoundingMode.HALF_UP);
        BigDecimal limitMb = BigDecimal.valueOf(limitBytes)
                .divide(BYTES_PER_MB, 1, RoundingMode.HALF_UP);

        DecimalFormat dfUsed = new DecimalFormat("0.0", PT_BR_SYMBOLS);
        String usedFormatted = dfUsed.format(usedMb);

        String limitFormatted;
        if (limitMb.stripTrailingZeros().scale() <= 0) {
            limitFormatted = String.valueOf(limitMb.longValue());
        } else {
            limitFormatted = new DecimalFormat("0.0", PT_BR_SYMBOLS).format(limitMb);
        }

        String prefix = "campanha".equalsIgnoreCase(scopeLabel)
                ? "Cota da campanha cheia"
                : "Cota pessoal cheia";

        return String.format("%s (%s de %s MB). Remova imagens para liberar espaço.",
                prefix, usedFormatted, limitFormatted);
    }

    @Transactional
    public void delete(String key, User user) {
        if (key == null || !STORAGE_KEY_PATTERN.matcher(key).matches()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Imagem não encontrada");
        }
        MediaAsset asset = mediaAssetRepository.findByStorageKeyForUpdate(key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Imagem não encontrada"));
        if (!asset.getOwnerId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Imagem não encontrada");
        }
        if (asset.getStatus() == MediaAssetStatus.CONFIRMED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Esta imagem está em uso. Remova-a na tela onde ela aparece.");
        }
        mediaAssetRepository.delete(asset);
        removeObjectAfterCommit(key);
    }

    private void removeObjectAfterCommit(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    fileStorageService.remove(key);
                } catch (Exception e) {
                    log.warn("Falha ao remover objeto {} do armazenamento; a reconciliação semanal remove o órfão", key, e);
                }
            }
        });
    }

    @Transactional
    public void deleteByCampaign(UUID campaignId) {
        if (campaignId == null) {
            return;
        }
        java.util.List<String> keys = mediaAssetRepository.findStorageKeysByCampaignId(campaignId);
        if (keys.isEmpty()) {
            return;
        }
        mediaAssetRepository.deleteByCampaignId(campaignId);
        for (String key : keys) {
            removeObjectAfterCommit(key);
        }
    }

    @Transactional
    public java.util.List<String> lockStorageKeysByOwnerAndCampaigns(UUID ownerId, java.util.Collection<UUID> campaignIds) {
        if (ownerId == null) {
            return java.util.List.of();
        }
        boolean hasCampaigns = campaignIds != null && !campaignIds.isEmpty();
        java.util.List<MediaAsset> locked = hasCampaigns
                ? mediaAssetRepository.findAllByOwnerIdOrCampaignIdsForUpdate(ownerId, campaignIds)
                : mediaAssetRepository.findAllByOwnerIdForUpdate(ownerId);
        return locked.stream()
                .map(MediaAsset::getStorageKey)
                .distinct()
                .toList();
    }

    @Transactional
    public void deleteByOwnerAndCampaigns(UUID ownerId, java.util.Collection<UUID> campaignIds) {
        java.util.List<String> keys = lockStorageKeysByOwnerAndCampaigns(ownerId, campaignIds);
        deleteLockedByOwnerAndCampaigns(ownerId, campaignIds, keys);
    }

    @Transactional
    public void deleteLockedByOwnerAndCampaigns(
            UUID ownerId,
            java.util.Collection<UUID> campaignIds,
            java.util.List<String> lockedKeys
    ) {
        if (ownerId == null || lockedKeys == null || lockedKeys.isEmpty()) {
            return;
        }
        boolean hasCampaigns = campaignIds != null && !campaignIds.isEmpty();
        if (hasCampaigns) {
            mediaAssetRepository.deleteByOwnerIdOrCampaignIds(ownerId, campaignIds);
        } else {
            mediaAssetRepository.deleteByOwnerId(ownerId);
        }
        for (String key : lockedKeys) {
            removeObjectAfterCommit(key);
        }
    }

    @Transactional
    public void deleteAssetAndObject(MediaAsset asset) {
        if (asset == null) {
            return;
        }
        java.util.Optional<MediaAsset> opt = mediaAssetRepository.findByStorageKeyForUpdate(asset.getStorageKey());
        if (opt.isEmpty()) {
            return;
        }
        MediaAsset locked = opt.get();
        if (asset.getStatus() == MediaAssetStatus.PENDING && locked.getStatus() == MediaAssetStatus.CONFIRMED) {
            log.info("Asset {} foi confirmado concorrentemente; cancelando remoção", asset.getStorageKey());
            return;
        }
        mediaAssetRepository.delete(locked);
        removeObjectAfterCommit(locked.getStorageKey());
    }

    @Transactional
    public void deleteRowOnly(UUID assetId) {
        mediaAssetRepository.deleteById(assetId);
    }
}
