package com.chronicles.repository;

import com.chronicles.domain.MediaAsset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface MediaAssetRepository extends JpaRepository<MediaAsset, UUID> {

    Optional<MediaAsset> findByStorageKey(String storageKey);

    @Query("SELECT COALESCE(SUM(m.sizeBytes), 0) FROM MediaAsset m WHERE m.ownerId = :ownerId AND m.campaignId IS NULL")
    long sumPersonalBytes(@Param("ownerId") UUID ownerId);

    @Query("SELECT COALESCE(SUM(m.sizeBytes), 0) FROM MediaAsset m WHERE m.campaignId = :campaignId")
    long sumCampaignBytes(@Param("campaignId") UUID campaignId);

    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(:key))) AS locked", nativeQuery = true)
    int lockScope(@Param("key") String key);
}
