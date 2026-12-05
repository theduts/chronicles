package com.chronicles.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.UUID;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class CharacterCampaignBaselineId implements Serializable {

    @Column(name = "character_id", nullable = false)
    private UUID characterId;

    @Column(name = "campaign_id", nullable = false)
    private UUID campaignId;
}
