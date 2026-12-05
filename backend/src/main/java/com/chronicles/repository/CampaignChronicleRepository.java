package com.chronicles.repository;

import com.chronicles.domain.CampaignChronicle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CampaignChronicleRepository extends JpaRepository<CampaignChronicle, UUID> {
    List<CampaignChronicle> findByCampaignIdOrderBySessionNumberAsc(UUID campaignId);
    List<CampaignChronicle> findByCampaignId(UUID campaignId);
    Optional<CampaignChronicle> findByIdAndCampaignId(UUID id, UUID campaignId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT c FROM CampaignChronicle c WHERE c.id = :id AND c.campaign.id = :campaignId")
    Optional<CampaignChronicle> findByIdAndCampaignIdForUpdate(
            @org.springframework.data.repository.query.Param("id") UUID id,
            @org.springframework.data.repository.query.Param("campaignId") UUID campaignId
    );

    boolean existsByCampaignIdAndSessionNumber(UUID campaignId, Integer sessionNumber);
    long countByCampaignId(UUID campaignId);
    void deleteAllByCampaignId(UUID campaignId);
}
