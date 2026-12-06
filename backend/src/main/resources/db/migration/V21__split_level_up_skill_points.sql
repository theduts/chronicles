-- =====================================================================
-- Chronicles RPG - Migration V21: Pontos de perícia por nível separados por perfil
-- Cap. 5, L413–414: conjurador (Poderes Mágicos ou Pontos de Fé) evolui pelo
-- método místico (+10 pontos de perícia por nível); os demais, pelo método
-- mundano (+25). Antes, todos ganhavam 35 (campo único "pericias").
-- O 1º nível continua sem pontos extras. V2/V15 já foram aplicadas e não são editadas.
-- =====================================================================

UPDATE system_rules
SET data = jsonb_set(
        data,
        '{niveis_personagem}',
        (
            SELECT jsonb_object_agg(
                       nivel,
                       (regras - 'pericias') || CASE
                           WHEN nivel = '1' THEN '{"pericias_mundanas": 0, "pericias_misticas": 0}'::jsonb
                           ELSE '{"pericias_mundanas": 25, "pericias_misticas": 10}'::jsonb
                       END
                   )
            FROM jsonb_each(data -> 'niveis_personagem') AS e(nivel, regras)
        )
    ),
    updated_at = CURRENT_TIMESTAMP
WHERE system_slug = 'daemon'
  AND rule_key = 'levelup'
  AND jsonb_typeof(data -> 'niveis_personagem') = 'object';
