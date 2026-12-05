CREATE TABLE character_campaign_baselines (
    character_id UUID NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
    campaign_id UUID NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    approved_hash CHAR(64) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (character_id, campaign_id)
);

CREATE INDEX idx_char_campaign_baselines_campaign ON character_campaign_baselines(campaign_id);

ALTER TABLE characters
    ADD COLUMN is_campaign_entry_pending BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE character_review_tickets
    ADD COLUMN ticket_type VARCHAR(16) NOT NULL DEFAULT 'EDIT'
        CONSTRAINT chk_review_tickets_type CHECK (ticket_type IN ('ENTRY', 'EDIT')),
    ADD COLUMN entry_integrity VARCHAR(24)
        CONSTRAINT chk_review_tickets_entry_integrity CHECK (
            entry_integrity IS NULL OR entry_integrity IN ('FIRST_ENTRY', 'UNCHANGED_REENTRY', 'MODIFIED_REENTRY')
        );
