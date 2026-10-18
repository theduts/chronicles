package com.chronicles.repository;

import com.chronicles.domain.CampaignInvite;
import com.chronicles.domain.CampaignInviteStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CampaignInviteRepository extends JpaRepository<CampaignInvite, UUID> {

    Optional<CampaignInvite> findByIdAndInviteeId(UUID id, UUID inviteeId);

    List<CampaignInvite> findAllByInviteeIdAndStatusAndCreatedAtAfterOrderByCreatedAtDesc(
            UUID inviteeId, CampaignInviteStatus status, Instant cutoff);

    Optional<CampaignInvite> findFirstByCampaignIdAndInviteeIdAndStatus(
            UUID campaignId, UUID inviteeId, CampaignInviteStatus status);
}
