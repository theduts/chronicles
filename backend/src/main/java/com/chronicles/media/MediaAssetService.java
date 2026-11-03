package com.chronicles.media;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.repository.MediaAssetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MediaAssetService {

    private final MediaAssetRepository mediaAssetRepository;
    private final Clock clock;

    @Transactional
    public MediaAsset reserve(UUID ownerId, UUID campaignId, ProcessedImage image) {
        String storageKey = UUID.randomUUID() + "." + image.extension();
        MediaAsset asset = MediaAsset.builder()
                .storageKey(storageKey)
                .ownerId(ownerId)
                .campaignId(campaignId)
                .contentType(image.contentType())
                .sizeBytes(image.bytes().length)
                .width(image.width())
                .height(image.height())
                .status(MediaAssetStatus.PENDING)
                .createdAt(clock.instant())
                .build();
        return mediaAssetRepository.save(asset);
    }

    @Transactional
    public void deleteRowOnly(UUID assetId) {
        mediaAssetRepository.deleteById(assetId);
    }
}
