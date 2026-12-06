-- V22: Tokens de redefinicao de senha (recuperacao por e-mail)
-- Ref: decisions/recuperacao_senha.md
--
-- So o hash SHA-256 do token e gravado (o token em si so existe no e-mail). O token e de uso unico: ao ser
-- consumido ou invalidado a linha e apagada. Os contadores de rate limit do fluxo reaproveitam login_attempts
-- (chaves sentinela '#pwreset:...'), sem tabela propria.

CREATE TABLE password_reset_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_password_reset_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_password_reset_tokens_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_password_reset_tokens_user_id ON password_reset_tokens (user_id);
CREATE INDEX idx_password_reset_tokens_expires_at ON password_reset_tokens (expires_at);
