package com.chronicles.repository;

import com.chronicles.domain.CampaignLore;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CampaignLoreRepository extends JpaRepository<CampaignLore, UUID> {
    List<CampaignLore> findByCampaignId(UUID campaignId);
    List<CampaignLore> findByCampaignIdAndIsVisibleTrue(UUID campaignId);
    Optional<CampaignLore> findByIdAndCampaignId(UUID id, UUID campaignId);
    void deleteAllByCampaignId(UUID campaignId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM CampaignLore l WHERE l.id = :id AND l.campaign.id = :campaignId")
    Optional<CampaignLore> findByIdAndCampaignIdForUpdate(@Param("id") UUID id, @Param("campaignId") UUID campaignId);
}
