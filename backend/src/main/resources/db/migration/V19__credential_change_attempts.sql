-- V19: Rate limiting de alteracao de credenciais da conta (senha, e-mail, username)
-- Ref: decisions/info_alteration.md (§4.2)

CREATE TABLE credential_change_attempts (
    user_id UUID NOT NULL,
    kind VARCHAR(32) NOT NULL
        CONSTRAINT chk_credential_change_attempts_kind
            CHECK (kind IN ('PASSWORD_CHECK', 'EMAIL_CHANGE', 'USERNAME_CHANGE')),
    attempt_count INT NOT NULL DEFAULT 0,
    blocked_until TIMESTAMPTZ NULL,
    first_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, kind)
);

CREATE INDEX idx_credential_change_attempts_last_attempt_at
    ON credential_change_attempts (last_attempt_at);
