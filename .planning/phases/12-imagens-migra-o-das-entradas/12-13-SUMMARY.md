# 12-13-SUMMARY: V13, Bestiário sem Imagem e Jobs de Limpeza Ativos por Padrão

## Visão Geral
Conclusão do plano **12-13-PLAN.md**, que finalizou o backend da Fase 12 com:
1. Decisão humana pela opção `full` (limpeza completa e irreversível).
2. Migration Flyway `V13__image_keys_cleanup_and_bestiary_portrait_drop.sql`:
   - Remoção da chave `portraitUrl` de todos os JSONBs de fichas (`sheet`, `proposed_sheet`, `sheet_last_level` de `characters`) e tickets (`changes` de `character_review_tickets`).
   - Anulação de `image_url` em `campaign_lore` de categoria `persona` vinculada a NPC (`data.npcId`).
   - Normalização e validação de escopo das 5 colunas de imagem (`characters.portrait_url`, `campaigns.illustration_url`, `campaign_npcs.portrait_url`, `campaign_chronicles.illustration_url`, `campaign_lore.image_url`).
   - Garantia de unicidade de chave (D-12) com precedência: `characters` > `campaigns` > `campaign_npcs` > `campaign_chronicles` > `campaign_lore`, e por data de criação (`created_at ASC, id ASC`) em cada tabela.
   - Confirmação de assets `PENDING` referenciados nas 5 colunas.
   - Criação de 5 índices parciais (`WHERE column IS NOT NULL`).
   - Remoção da coluna `portrait_url` da tabela `bestiary_monsters`.
3. Remoção do campo `portraitUrl` do domínio e API do Bestiário (`BestiaryMonster`, `BestiaryRequest`, `BestiaryResponse`, `BestiaryService`) com ignoramento automático de campos desconhecidos.
4. Ativação por padrão dos jobs de limpeza com checagem de referências reais (D-14):
   - `media.cleanup.pending-enabled: true`
   - `media.cleanup.unreferenced-enabled: true`
   - `media.cleanup.orphan-objects-enabled: false` (permanece desligado)
5. Documentação DDL atualizada em `backend/DATABASE_DESIGN.md` (Regra 10).

## Decisão Tomada
- Opção escolhida no Checkpoint Task 1: **`full`** (Limpeza completa).

## Verificações e Testes
- `V13ImageKeyMigrationTest`: Teste de integração idempotente executando a migration V13 duas vezes sobre dados legados semeados.
- `BestiaryAndSpellsControllerTest`: Testes atualizados validando que `GET /api/bestiary` não retorna `portraitUrl` e `POST /api/bestiary` com `portraitUrl` no payload ignora o campo e cria o registro com HTTP 201 Created.
- `MediaCleanupJobTest`: Teste do `defaultJob` (com flags padrão `pending-enabled=true`) confirmando remoção de PENDING >24h sem referência e preservação quando referenciado em `campaign_lore`, além de teste com flag desligada explícita.
- `MediaReconciliationJobTest`: Teste do `defaultJob` (com flags padrão `unreferenced-enabled=true`) confirmando remoção de CONFIRMED >24h sem referência e preservação quando referenciado em `campaigns.illustration_url`, além de teste com flag desligada explícita.
- Suíte completa de backend: **421 testes executados, 0 falhas, 0 erros (BUILD SUCCESS)**.
