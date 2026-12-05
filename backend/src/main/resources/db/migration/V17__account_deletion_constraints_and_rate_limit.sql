-- =====================================================================
-- Chronicles RPG - Migration V17: Account Deletion FKs & Rate Limiting
-- Flyway Versioned Migration
-- =====================================================================

-- 1. Ajustar FKs de character_review_tickets para permitir exclusão física de users
ALTER TABLE character_review_tickets
    DROP CONSTRAINT IF EXISTS character_review_tickets_player_id_fkey,
    DROP CONSTRAINT IF EXISTS character_review_tickets_reviewer_id_fkey;

ALTER TABLE character_review_tickets
    ADD CONSTRAINT fk_review_tickets_player
        FOREIGN KEY (player_id) REFERENCES users(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_review_tickets_reviewer
        FOREIGN KEY (reviewer_id) REFERENCES users(id) ON DELETE SET NULL;

-- 2. Tabela de rate limiting progressivo para DELETE /api/users/me (sem FK, como join_attempts)
CREATE TABLE account_deletion_attempts (
    user_id UUID PRIMARY KEY,
    attempt_count INT NOT NULL DEFAULT 0,
    blocked_until TIMESTAMPTZ NULL,
    first_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_account_deletion_attempts_last_attempt_at
    ON account_deletion_attempts (last_attempt_at);
