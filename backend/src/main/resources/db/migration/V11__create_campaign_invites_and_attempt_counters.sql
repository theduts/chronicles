-- =====================================================================
-- Chronicles RPG - Migration V11: convites de campanha e contadores de tentativas
-- Flyway Versioned Migration
-- =====================================================================

CREATE TABLE campaign_invites (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    campaign_id UUID NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    invitee_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    invited_by UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    responded_at TIMESTAMPTZ NULL,
    CONSTRAINT chk_campaign_invites_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED'))
);

-- Apenas um convite PENDING por (campanha, convidado)
CREATE UNIQUE INDEX uq_campaign_invites_pending ON campaign_invites (campaign_id, invitee_user_id) WHERE status = 'PENDING';
CREATE INDEX idx_campaign_invites_invitee ON campaign_invites (invitee_user_id, status);
CREATE INDEX idx_campaign_invites_campaign ON campaign_invites (campaign_id, status);
CREATE INDEX idx_campaign_invites_created_at ON campaign_invites (created_at);

-- Tentativas de /campaigns/join com codigo invalido (sem FK, como login_attempts)
CREATE TABLE join_attempts (
    user_id UUID PRIMARY KEY,
    attempt_count INT NOT NULL DEFAULT 0,
    blocked_until TIMESTAMPTZ NULL,
    first_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_join_attempts_last_attempt_at ON join_attempts (last_attempt_at);

-- Convites enviados por hora por usuario (sem FK)
CREATE TABLE invite_attempts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_invite_attempts_user_created ON invite_attempts (user_id, created_at);
