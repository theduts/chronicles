package com.chronicles.repository;

import com.chronicles.domain.CampaignNpc;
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
public interface CampaignNpcRepository extends JpaRepository<CampaignNpc, UUID> {
    List<CampaignNpc> findByCampaignIdOrderByCreatedAtDesc(UUID campaignId);
    List<CampaignNpc> findByCampaignIdAndIsPersonaTrueOrderByCreatedAtDesc(UUID campaignId);
    List<CampaignNpc> findByCampaignIdAndIsTemplateTrueOrderByCreatedAtDesc(UUID campaignId);
    Optional<CampaignNpc> findByIdAndCampaignId(UUID id, UUID campaignId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT n FROM CampaignNpc n WHERE n.id = :id AND n.campaign.id = :campaignId")
    Optional<CampaignNpc> findByIdAndCampaignIdForUpdate(@Param("id") UUID id, @Param("campaignId") UUID campaignId);
}
