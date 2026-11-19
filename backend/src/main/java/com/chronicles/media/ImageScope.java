package com.chronicles.media;

import com.chronicles.domain.MediaAsset;

import java.util.Objects;
import java.util.UUID;

/**
 * Escopo de autorização para associação de imagens persistidas.
 * - personal: asset sem campanha cujo dono seja o ownerId.
 * - campaign: asset vinculado à campanha campaignId.
 */
public record ImageScope(UUID ownerId, UUID campaignId) {

    public static ImageScope personal(UUID ownerId) {
        return new ImageScope(ownerId, null);
    }

    public static ImageScope campaign(UUID campaignId) {
        return new ImageScope(null, campaignId);
    }

    public boolean accepts(MediaAsset asset) {
        if (asset == null) {
            return false;
        }
        if (campaignId != null) {
            return Objects.equals(campaignId, asset.getCampaignId());
        }
        return asset.getCampaignId() == null && Objects.equals(ownerId, asset.getOwnerId());
    }
}
