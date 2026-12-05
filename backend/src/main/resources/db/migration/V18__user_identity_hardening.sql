-- V18: Hardening de identidade de usuarios (username unico case-insensitive, token_version e auditoria)
-- Ref: decisions/info_alteration.md (§2.1)

ALTER TABLE users
    ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN password_changed_at TIMESTAMPTZ NULL,
    ADD COLUMN username_renamed_at TIMESTAMPTZ NULL;

-- Deduplicacao deterministica de LOWER(username) e de usernames com '@' que colidem com o e-mail de outra conta.
-- A conta mais antiga (created_at ASC, id ASC) preserva o username original; as demais recebem sufixo _2, _3, ...
DO $$
DECLARE
    rec RECORD;
    base_name TEXT;
    suffix INT;
    candidate TEXT;
    max_base_len INT;
BEGIN
    -- Caso A: duplicatas de LOWER(username)
    FOR rec IN
        SELECT id, username
        FROM (
            SELECT id, username,
                   ROW_NUMBER() OVER (PARTITION BY LOWER(username) ORDER BY created_at ASC, id ASC) AS rn
            FROM users
        ) ranked
        WHERE rn > 1
        ORDER BY rn ASC, id ASC
    LOOP
        base_name := TRIM(rec.username);
        suffix := 2;
        LOOP
            max_base_len := 100 - LENGTH('_' || suffix::TEXT);
            candidate := LEFT(base_name, max_base_len) || '_' || suffix::TEXT;
            EXIT WHEN NOT EXISTS (
                SELECT 1 FROM users u WHERE LOWER(u.username) = LOWER(candidate) AND u.id <> rec.id
            );
            suffix := suffix + 1;
        END LOOP;

        UPDATE users
        SET username = candidate,
            username_renamed_at = CURRENT_TIMESTAMP
        WHERE id = rec.id;
    END LOOP;

    -- Caso B: username legado contendo '@' que coincide com o e-mail de outra conta
    FOR rec IN
        SELECT u.id, u.username
        FROM users u
        WHERE u.username LIKE '%@%'
          AND EXISTS (
              SELECT 1 FROM users other
              WHERE other.id <> u.id
                AND LOWER(other.email) = LOWER(u.username)
          )
        ORDER BY u.created_at ASC, u.id ASC
    LOOP
        base_name := REPLACE(TRIM(rec.username), '@', '_');
        suffix := 2;
        LOOP
            max_base_len := 100 - LENGTH('_' || suffix::TEXT);
            candidate := LEFT(base_name, max_base_len) || '_' || suffix::TEXT;
            EXIT WHEN NOT EXISTS (
                SELECT 1 FROM users u WHERE LOWER(u.username) = LOWER(candidate) AND u.id <> rec.id
            );
            suffix := suffix + 1;
        END LOOP;

        UPDATE users
        SET username = candidate,
            username_renamed_at = CURRENT_TIMESTAMP
        WHERE id = rec.id;
    END LOOP;
END $$;

DROP INDEX IF EXISTS idx_users_username;
CREATE UNIQUE INDEX ux_users_username_lower ON users (LOWER(username));
