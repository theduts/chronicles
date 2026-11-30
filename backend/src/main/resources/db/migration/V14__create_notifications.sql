-- =====================================================================
-- Chronicles RPG - Migration V14: notificacoes do sistema
-- Flyway Versioned Migration
-- =====================================================================

CREATE TABLE notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    recipient_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type VARCHAR(40) NOT NULL,
    campaign_id UUID NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    actor_user_id UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    ref_id UUID NULL,
    read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at TIMESTAMPTZ NULL,
    CONSTRAINT chk_notifications_type CHECK (type IN (
        'INVITE_RECEIVED', 'INVITE_DECLINED',
        'PLAYER_JOINED', 'PLAYER_LEFT', 'PLAYER_REMOVED',
        'REVIEW_REQUESTED', 'REVIEW_APPROVED', 'REVIEW_REJECTED',
        'PORTRAIT_REMOVED'
    )),
    CONSTRAINT chk_notifications_read_at CHECK ((read AND read_at IS NOT NULL) OR (NOT read AND read_at IS NULL))
);

CREATE INDEX idx_notifications_recipient_read ON notifications (recipient_user_id, read, created_at DESC, id DESC);
CREATE INDEX idx_notifications_campaign ON notifications (campaign_id);
CREATE INDEX idx_notifications_actor ON notifications (actor_user_id);
CREATE INDEX idx_notifications_created_at ON notifications (created_at);
CREATE INDEX idx_notifications_read_at ON notifications (read_at) WHERE read;
