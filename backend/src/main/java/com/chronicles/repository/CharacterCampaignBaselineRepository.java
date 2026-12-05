package com.chronicles.repository;

import com.chronicles.domain.CharacterCampaignBaseline;
import com.chronicles.domain.CharacterCampaignBaselineId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CharacterCampaignBaselineRepository extends JpaRepository<CharacterCampaignBaseline, CharacterCampaignBaselineId> {
}
