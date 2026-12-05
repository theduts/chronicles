package com.chronicles.repository;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MediaAssetRepository extends JpaRepository<MediaAsset, UUID> {

    Optional<MediaAsset> findByStorageKey(String storageKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MediaAsset m WHERE m.storageKey = :key")
    Optional<MediaAsset> findByStorageKeyForUpdate(@Param("key") String key);

    @Query("SELECT COALESCE(SUM(m.sizeBytes), 0) FROM MediaAsset m WHERE m.ownerId = :ownerId AND m.campaignId IS NULL")
    long sumPersonalBytes(@Param("ownerId") UUID ownerId);

    @Query("SELECT COALESCE(SUM(m.sizeBytes), 0) FROM MediaAsset m WHERE m.campaignId = :campaignId")
    long sumCampaignBytes(@Param("campaignId") UUID campaignId);

    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(:key))) AS locked", nativeQuery = true)
    int lockScope(@Param("key") String key);

    @Query("SELECT m.storageKey FROM MediaAsset m WHERE m.campaignId = :campaignId")
    List<String> findStorageKeysByCampaignId(@Param("campaignId") UUID campaignId);

    @Modifying
    long deleteByCampaignId(@Param("campaignId") UUID campaignId);

    @Query("SELECT DISTINCT m.storageKey FROM MediaAsset m WHERE m.ownerId = :ownerId")
    List<String> findDistinctStorageKeysByOwnerId(@Param("ownerId") UUID ownerId);

    @Query("SELECT DISTINCT m.storageKey FROM MediaAsset m WHERE m.ownerId = :ownerId OR m.campaignId IN :campaignIds")
    List<String> findDistinctStorageKeysByOwnerIdOrCampaignIds(
            @Param("ownerId") UUID ownerId,
            @Param("campaignIds") java.util.Collection<UUID> campaignIds
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MediaAsset m WHERE m.ownerId = :ownerId ORDER BY m.storageKey ASC")
    List<MediaAsset> findAllByOwnerIdForUpdate(@Param("ownerId") UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MediaAsset m WHERE m.ownerId = :ownerId OR m.campaignId IN :campaignIds ORDER BY m.storageKey ASC")
    List<MediaAsset> findAllByOwnerIdOrCampaignIdsForUpdate(
            @Param("ownerId") UUID ownerId,
            @Param("campaignIds") java.util.Collection<UUID> campaignIds
    );

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM MediaAsset m WHERE m.ownerId = :ownerId")
    int deleteByOwnerId(@Param("ownerId") UUID ownerId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM MediaAsset m WHERE m.ownerId = :ownerId OR m.campaignId IN :campaignIds")
    int deleteByOwnerIdOrCampaignIds(
            @Param("ownerId") UUID ownerId,
            @Param("campaignIds") java.util.Collection<UUID> campaignIds
    );

    List<MediaAsset> findByStatusAndCreatedAtBefore(MediaAssetStatus status, Instant cutoff);

    List<MediaAsset> findByCreatedAtBefore(Instant cutoff);

    @Query("SELECT m.storageKey FROM MediaAsset m")
    List<String> findAllStorageKeys();
}
