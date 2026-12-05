package com.chronicles.dto.account;

import lombok.Builder;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Builder
public record AccountDeletionSummaryResponse(
        String email,
        List<CharacterItem> characters,
        List<CampaignItem> campaigns,
        long notesCount,
        long totalNpcsCount,
        long totalCustomBeastsCount
) {
    @Builder
    public record CharacterItem(
            UUID id,
            String name,
            int level
    ) {}

    @Builder
    public record CampaignItem(
            UUID id,
            String name,
            Instant createdAt,
            long linkedPlayersCount,
            long chroniclesCount,
            long galleryCount,
            long personasCount,
            long deitiesCount,
            long locationsCount,
            long mapsCount,
            long factionsCount,
            long npcsCount,
            long customBeastsCount,
            long contractsCount
    ) {}
}
