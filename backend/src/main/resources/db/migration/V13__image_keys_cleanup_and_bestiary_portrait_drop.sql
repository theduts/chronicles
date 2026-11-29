-- =====================================================================
-- Chronicles RPG - Migration V13: Limpeza de chaves de imagem, normalização e remoção de portrait_url do Bestiário
-- Flyway Versioned Migration (Fase 12: Imagens - Migração das Entradas)
-- =====================================================================

-- 1. Remoção da chave 'portraitUrl' de todos os JSONBs de fichas e tickets
UPDATE characters
SET sheet = sheet - 'portraitUrl'
WHERE sheet ? 'portraitUrl';

UPDATE characters
SET proposed_sheet = proposed_sheet - 'portraitUrl'
WHERE proposed_sheet ? 'portraitUrl';

UPDATE characters
SET sheet_last_level = sheet_last_level - 'portraitUrl'
WHERE sheet_last_level ? 'portraitUrl';

UPDATE character_review_tickets
SET changes = changes - 'portraitUrl'
WHERE changes ? 'portraitUrl';

-- 2. Limpeza de persona da Lore vinculada a NPC (D-11: não possui imagem própria)
UPDATE campaign_lore
SET image_url = NULL
WHERE LOWER(category) = 'persona'
  AND data IS NOT NULL
  AND data->>'npcId' IS NOT NULL
  AND length(trim(data->>'npcId')) > 0;

-- 3. Normalização das 5 colunas de imagem: extração do storage_key e validação de escopo
-- Characters: portrait_url -> escopo pessoal (campaign_id IS NULL AND owner_id = characters.user_id)
UPDATE characters c
SET portrait_url = (
    SELECT ma.storage_key
    FROM media_assets ma
    WHERE ma.storage_key = substring(c.portrait_url from '([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(png|jpg))($|[?#])')
      AND ma.campaign_id IS NULL
      AND ma.owner_id = c.user_id
)
WHERE c.portrait_url IS NOT NULL;

-- Campaigns: illustration_url -> escopo da própria campanha (campaign_id = campaigns.id)
UPDATE campaigns c
SET illustration_url = (
    SELECT ma.storage_key
    FROM media_assets ma
    WHERE ma.storage_key = substring(c.illustration_url from '([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(png|jpg))($|[?#])')
      AND ma.campaign_id = c.id
)
WHERE c.illustration_url IS NOT NULL;

-- Campaign NPCs: portrait_url -> escopo da campanha vinculada (campaign_id = campaign_npcs.campaign_id)
UPDATE campaign_npcs cn
SET portrait_url = (
    SELECT ma.storage_key
    FROM media_assets ma
    WHERE ma.storage_key = substring(cn.portrait_url from '([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(png|jpg))($|[?#])')
      AND cn.campaign_id IS NOT NULL
      AND ma.campaign_id = cn.campaign_id
)
WHERE cn.portrait_url IS NOT NULL;

-- Campaign Chronicles: illustration_url -> escopo da campanha vinculada (campaign_id = campaign_chronicles.campaign_id)
UPDATE campaign_chronicles cc
SET illustration_url = (
    SELECT ma.storage_key
    FROM media_assets ma
    WHERE ma.storage_key = substring(cc.illustration_url from '([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(png|jpg))($|[?#])')
      AND cc.campaign_id IS NOT NULL
      AND ma.campaign_id = cc.campaign_id
)
WHERE cc.illustration_url IS NOT NULL;

-- Campaign Lore: image_url -> escopo da campanha vinculada (campaign_id = campaign_lore.campaign_id)
UPDATE campaign_lore cl
SET image_url = (
    SELECT ma.storage_key
    FROM media_assets ma
    WHERE ma.storage_key = substring(cl.image_url from '([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(png|jpg))($|[?#])')
      AND cl.campaign_id IS NOT NULL
      AND ma.campaign_id = cl.campaign_id
)
WHERE cl.image_url IS NOT NULL;

-- 4. Garantia de unicidade de referência por chave (D-12)
-- Ordem de precedência: characters > campaigns > campaign_npcs > campaign_chronicles > campaign_lore
-- Dentro da mesma tabela: prevalece o registro mais antigo (created_at ASC, id ASC)

-- (a) Deduplicação interna em characters
UPDATE characters c
SET portrait_url = NULL
WHERE c.portrait_url IS NOT NULL
  AND EXISTS (
    SELECT 1 FROM characters c_older
    WHERE c_older.portrait_url = c.portrait_url
      AND (c_older.created_at < c.created_at OR (c_older.created_at = c.created_at AND c_older.id < c.id))
  );

-- (b) Campaigns: contra characters e interna
UPDATE campaigns c
SET illustration_url = NULL
WHERE c.illustration_url IS NOT NULL
  AND EXISTS (
    SELECT 1 FROM characters ch WHERE ch.portrait_url = c.illustration_url
  );

UPDATE campaigns c
SET illustration_url = NULL
WHERE c.illustration_url IS NOT NULL
  AND EXISTS (
    SELECT 1 FROM campaigns c_older
    WHERE c_older.illustration_url = c.illustration_url
      AND (c_older.created_at < c.created_at OR (c_older.created_at = c.created_at AND c_older.id < c.id))
  );

-- (c) Campaign NPCs: contra characters, campaigns e interna
UPDATE campaign_npcs cn
SET portrait_url = NULL
WHERE cn.portrait_url IS NOT NULL
  AND (
    EXISTS (SELECT 1 FROM characters ch WHERE ch.portrait_url = cn.portrait_url)
    OR EXISTS (SELECT 1 FROM campaigns cp WHERE cp.illustration_url = cn.portrait_url)
  );

UPDATE campaign_npcs cn
SET portrait_url = NULL
WHERE cn.portrait_url IS NOT NULL
  AND EXISTS (
    SELECT 1 FROM campaign_npcs cn_older
    WHERE cn_older.portrait_url = cn.portrait_url
      AND (cn_older.created_at < cn.created_at OR (cn_older.created_at = cn.created_at AND cn_older.id < cn.id))
  );

-- (d) Campaign Chronicles: contra characters, campaigns, campaign_npcs e interna
UPDATE campaign_chronicles cc
SET illustration_url = NULL
WHERE cc.illustration_url IS NOT NULL
  AND (
    EXISTS (SELECT 1 FROM characters ch WHERE ch.portrait_url = cc.illustration_url)
    OR EXISTS (SELECT 1 FROM campaigns cp WHERE cp.illustration_url = cc.illustration_url)
    OR EXISTS (SELECT 1 FROM campaign_npcs cn WHERE cn.portrait_url = cc.illustration_url)
  );

UPDATE campaign_chronicles cc
SET illustration_url = NULL
WHERE cc.illustration_url IS NOT NULL
  AND EXISTS (
    SELECT 1 FROM campaign_chronicles cc_older
    WHERE cc_older.illustration_url = cc.illustration_url
      AND (cc_older.created_at < cc.created_at OR (cc_older.created_at = cc.created_at AND cc_older.id < cc.id))
  );

-- (e) Campaign Lore: contra characters, campaigns, campaign_npcs, campaign_chronicles e interna
UPDATE campaign_lore cl
SET image_url = NULL
WHERE cl.image_url IS NOT NULL
  AND (
    EXISTS (SELECT 1 FROM characters ch WHERE ch.portrait_url = cl.image_url)
    OR EXISTS (SELECT 1 FROM campaigns cp WHERE cp.illustration_url = cl.image_url)
    OR EXISTS (SELECT 1 FROM campaign_npcs cn WHERE cn.portrait_url = cl.image_url)
    OR EXISTS (SELECT 1 FROM campaign_chronicles cc WHERE cc.illustration_url = cl.image_url)
  );

UPDATE campaign_lore cl
SET image_url = NULL
WHERE cl.image_url IS NOT NULL
  AND EXISTS (
    SELECT 1 FROM campaign_lore cl_older
    WHERE cl_older.image_url = cl.image_url
      AND (cl_older.created_at < cl.created_at OR (cl_older.created_at = cl.created_at AND cl_older.id < cl.id))
  );

-- 5. Confirmação dos media_assets referenciados nas 5 colunas
UPDATE media_assets ma
SET status = 'CONFIRMED',
    confirmed_at = COALESCE(confirmed_at, CURRENT_TIMESTAMP)
WHERE ma.status = 'PENDING'
  AND (
    EXISTS (SELECT 1 FROM characters ch WHERE ch.portrait_url = ma.storage_key)
    OR EXISTS (SELECT 1 FROM campaigns cp WHERE cp.illustration_url = ma.storage_key)
    OR EXISTS (SELECT 1 FROM campaign_npcs cn WHERE cn.portrait_url = ma.storage_key)
    OR EXISTS (SELECT 1 FROM campaign_chronicles cc WHERE cc.illustration_url = ma.storage_key)
    OR EXISTS (SELECT 1 FROM campaign_lore cl WHERE cl.image_url = ma.storage_key)
  );

-- 6. Índices parciais para otimizar checagem de referências
CREATE INDEX IF NOT EXISTS idx_characters_portrait_url ON characters (portrait_url) WHERE portrait_url IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_campaigns_illustration_url ON campaigns (illustration_url) WHERE illustration_url IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_campaign_npcs_portrait_url ON campaign_npcs (portrait_url) WHERE portrait_url IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_campaign_chronicles_illustration_url ON campaign_chronicles (illustration_url) WHERE illustration_url IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_campaign_lore_image_url ON campaign_lore (image_url) WHERE image_url IS NOT NULL;

-- 7. Remoção da coluna portrait_url do Bestiário (D-10)
ALTER TABLE bestiary_monsters DROP COLUMN IF EXISTS portrait_url;
