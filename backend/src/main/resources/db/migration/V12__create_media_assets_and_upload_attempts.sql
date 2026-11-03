-- =====================================================================
-- Chronicles RPG - Migration V12: media_assets e contador de envios de imagem
-- Flyway Versioned Migration
-- =====================================================================

CREATE TABLE media_assets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    storage_key VARCHAR(64) NOT NULL UNIQUE,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    campaign_id UUID NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    content_type VARCHAR(30) NOT NULL CONSTRAINT chk_media_assets_content_type CHECK (content_type IN ('image/png', 'image/jpeg')),
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    width INT NOT NULL,
    height INT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CONSTRAINT chk_media_assets_status CHECK (status IN ('PENDING', 'CONFIRMED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    confirmed_at TIMESTAMPTZ NULL
);

CREATE INDEX idx_media_assets_owner_personal ON media_assets (owner_id) WHERE campaign_id IS NULL;
CREATE INDEX idx_media_assets_campaign ON media_assets (campaign_id);
CREATE INDEX idx_media_assets_status_created ON media_assets (status, created_at);

CREATE TABLE media_upload_attempts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_media_upload_attempts_user_created ON media_upload_attempts (user_id, created_at);
