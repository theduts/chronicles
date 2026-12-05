package com.chronicles.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@Table(name = "character_campaign_baselines")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CharacterCampaignBaseline {

    @EmbeddedId
    private CharacterCampaignBaselineId id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "approved_hash", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String approvedHash;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
