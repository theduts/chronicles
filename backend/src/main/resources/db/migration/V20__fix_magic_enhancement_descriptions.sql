-- =====================================================================
-- Chronicles RPG - Migration V20: Corrige a descrição de Pontos de Fé
-- A Fé é uma reserva própria, gasta para ativar a magia divina
-- (1 ponto de Fé = 1 ponto de Focus temporário), e não "Fé/Focus".
-- Todo divino ganha +1 de Fé por nível acima do 1º (decisão §3.3, opção b),
-- e o aprimoramento é incompatível com Poderes Mágicos (decisão D2).
-- Ver decisions/magia_fe_reestruturação.md. V2/V15 já foram aplicadas e não são editadas.
-- =====================================================================

UPDATE system_rules
SET data = jsonb_set(jsonb_set(jsonb_set(jsonb_set(jsonb_set(data,
        '{pontos_de_fe,niveis,0,descricao}',
        to_jsonb('Seguidor. Concede 1 Ponto de Fé inicial (+1 por nível acima do 1º). A Fé é a reserva gasta para ativar magia divina: cada ponto de Fé vira 1 ponto de Focus temporário. Recupera 1 ponto por meia hora de oração em local calmo. Incompatível com Poderes Mágicos.'::text)),
        '{pontos_de_fe,niveis,1,descricao}',
        to_jsonb('Fiel. Concede 2 Pontos de Fé iniciais (+1 por nível acima do 1º). Exige dedicação à doutrina e regras da entidade devotada.'::text)),
        '{pontos_de_fe,niveis,2,descricao}',
        to_jsonb('Entusiasta. Concede 3 Pontos de Fé iniciais (+1 por nível acima do 1º). Exige forte dedicação e cumprimento sério das obrigações religiosas.'::text)),
        '{pontos_de_fe,niveis,3,descricao}',
        to_jsonb('Fanático. Concede 5 Pontos de Fé iniciais (+1 por nível acima do 1º). Exige devoção absoluta e inflexível às leis divinas da entidade.'::text)),
        '{pontos_de_fe,niveis,4,descricao}',
        to_jsonb('Radical. Concede 7 Pontos de Fé iniciais (+1 por nível acima do 1º). O personagem vive estritamente sob as regras e dogmas severos da fé.'::text)),
    updated_at = CURRENT_TIMESTAMP
WHERE system_slug = 'daemon'
  AND rule_key = 'aprimoramentos'
  AND jsonb_array_length(data -> 'pontos_de_fe' -> 'niveis') = 5;
