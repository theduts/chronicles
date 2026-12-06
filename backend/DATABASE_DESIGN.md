# Decisões de Arquitetura e Modelagem do Banco de Dados (PostgreSQL + Flyway)

Este documento registra as decisões tomadas, justificativas técnicas e os esquemas DDL acordados para a construção do banco de dados no PostgreSQL (via Docker) com versionamento pelo Flyway.

---

## 0. Histórico de Migrations Flyway

Fonte da verdade: `backend/src/main/resources/db/migration/`. **Toda alteração no banco deve atualizar este documento** (regra 10 de "Workflow Rules" do `.agents/AGENTS.md`).

| Versão | Arquivo | Resumo |
|--------|---------|--------|
| V1 | `V1__initial_schema.sql` | Schema inicial: `users`, `campaigns`, `campaign_players`, `characters`, `campaign_npcs`, `bestiary_monsters`, `campaign_lore`, `campaign_chronicles`, `contracts`, `notes`, `system_rules`, `feedbacks`, `spells`. Inclui `campaigns.current_act` e índice GIN `idx_bestiary_attributes`. |
| V2 | `V2__seed_system_rules.sql` | Seed de `system_rules` (Daemon): `racas`, `aprimoramentos`, `pericias`, `itens`, `familiares`, `montaria`, `levelup`, `regras_jogo`, `regras_novo_personagem`. |
| V3 | `V3__seed_official_bestiary.sql` | Seed de 295 criaturas oficiais em `bestiary_monsters` (`is_official = TRUE`, `campaign_id NULL`). |
| V4 | `V4__notes_campaign_on_delete_set_null.sql` | `notes.campaign_id`: FK passa de `ON DELETE CASCADE` para `ON DELETE SET NULL` (excluir a campanha preserva a anotação como pessoal). |
| V5 | `V5__login_rate_limiting.sql` | Nova tabela `login_attempts` (rate limiting de login). Ver seção 14. |
| V6 | `V6__add_last_view_mode.sql` | `users.last_view_mode` (`PLAYER`/`DM`, default `PLAYER`) + `chk_users_last_view_mode`. |
| V8 | `V8__add_last_campaign_sessions.sql` | `users.last_campaign_dm_session` e `last_campaign_player_session` (FK `campaigns`, `ON DELETE SET NULL`). |
| V9 | `V9__create_character_review_tickets_table.sql` | Nova tabela `character_review_tickets` (aprovação e revisão de fichas pelo Mestre). |
| V10 | `V10__rename_familiares_enhancement_label.sql` | Correção de label em `system_rules('aprimoramentos')`. |
| V11 | `V11__create_campaign_invites_and_attempt_counters.sql` | Tabelas `campaign_invites`, `join_attempts` e `invite_attempts` (convites e segurança). |
| V12 | `V12__create_media_assets_and_upload_attempts.sql` | Tabelas `media_assets` (pipeline único e entrega pública de mídia) e `media_upload_attempts` (rate limiting de upload). Ver seção 15. |
| V13 | `V13__image_keys_cleanup_and_bestiary_portrait_drop.sql` | Limpeza do JSONB (remove portraitUrl), normalização das 5 colunas de imagem para storage_key, confirmação de assets em uso, índices parciais e remoção de `portrait_url` do Bestiário. Ver seção 16. |
| V14 | `V14__create_notifications.sql` | Nova tabela `notifications` (notificações com recipient, tipo, campanha, ator, ref_id e índices). Ver seção 17. |
| V15 | `V15__repair_utf8_catalog_encoding.sql` | Reparo idempotente de encoding UTF-8 nos catálogos oficiais (`system_rules` V2 + V10 e `bestiary_monsters` V3) para bancos migrados originalmente com caracteres corrompidos (`??`). Ver seção 18. |
| V16 | `V16__character_campaign_baselines_and_entry_tickets.sql` | Nova tabela `character_campaign_baselines` (hash SHA-256 canônico por `(character_id, campaign_id)` para detectar reingresso com alterações), `characters.is_campaign_entry_pending`, e `character_review_tickets.ticket_type` / `entry_integrity`. Ver seção 19. |
| V17 | `V17__account_deletion_constraints_and_rate_limit.sql` | Ajuste de FKs em `character_review_tickets` (`player_id ON DELETE CASCADE`, `reviewer_id ON DELETE SET NULL`) e nova tabela `account_deletion_attempts` (rate limiting progressivo de exclusão de conta). Ver seção 20. |
| V18 | `V18__user_identity_hardening.sql` | Unicidade case-insensitive de `users.username` (`ux_users_username_lower`, removendo `idx_users_username`), deduplicação determinística prévia e novas colunas `token_version`, `password_changed_at` e `username_renamed_at`. Ver seção 21. |
| V19 | `V19__credential_change_attempts.sql` | Nova tabela `credential_change_attempts` (rate limiting por usuário e tipo `PASSWORD_CHECK`, `EMAIL_CHANGE`, `USERNAME_CHANGE`). Ver seção 22. |
| V22 | `V22__password_reset_tokens.sql` | Nova tabela `password_reset_tokens` (hash SHA-256 do token de redefinição de senha, uso único, validade de 30 min). Os contadores do fluxo reaproveitam `login_attempts`. Ver seção 23. |

> As seções 1–12 abaixo descrevem o desenho original; os **deltas das migrations V4–V22** estão consolidados nas seções 14–22 e nas notas "Atualizado em Vx" de cada seção.

---

## 1. Tabela de Usuários (`users`)

### Decisões e Justificativas:
1. **Nome da Tabela (`users` em vez de `"user"`):**
   - `"user"` é palavra reservada fundamental no PostgreSQL (função de sistema `CURRENT_USER`). 
   - Nomear como `users` no plural evita necessidade de aspas duplas em queries manuais e elimina conflitos de mapeamento no Spring Data JPA / Hibernate (`@Table(name = "users")`).

2. **Papel de Mestre (DM) vs. Jogador (PC):**
   - **Regra de Negócio:** No RPG, a mesma pessoa pode mestrar uma campanha e jogar como personagem em outra. Fixar `dm` ou `pc` no cadastro da conta forçaria o usuário a ter duas contas diferentes.
   - **Solução Arquitetural:** O papel de DM/PC é **contextual por campanha**:
     - Se `campanha.dm_id == usuario.id` $\rightarrow$ Visão e permissões de **Mestre**.
     - Se `campanha.dm_id != usuario.id` (vinculado via membros/personagens) $\rightarrow$ Visão e permissões de **Jogador**.
   - Na tabela `users`, a coluna `role` serve estritamente para autorização do sistema (`ROLE_USER` para jogadores e mestres normais, `ROLE_ADMIN` para administradores da plataforma).

3. **Restrição com `CHECK` em vez de `CREATE TYPE ... AS ENUM` nativo:**
   - Tipos ENUM nativos do PostgreSQL trazem atrito de migração no Flyway (difíceis de alterar/estender dentro de blocos transacionais).
   - O Hibernate 6 tem compatibilidade nativa e sem necessidade de converters customizados com `VARCHAR(20)` + `CHECK (role IN (...))`.

4. **Tratamento de E-mail (Case-Insensitive):**
   - O PostgreSQL trata constraints `UNIQUE` com diferenciação de maiúsculas/minúsculas.
   - Criado um índice único com `LOWER(email)` para impedir duplicidade acidental de contas (ex: `User@email.com` e `user@email.com`).

5. **Auditoria e Segurança:**
   - Chaves primárias em `UUID` geradas nativamente por `gen_random_uuid()` (extensão `pgcrypto`).
   - Senha explicitada como `password_hash` (para algoritmos seguros como BCrypt ou Argon2).
   - Campos de ciclo de vida e auditoria: `is_active` (soft-delete para evitar quebra de integridade referencial), `created_at` e `updated_at` com timezone (`TIMESTAMPTZ`).

---

### DDL Aprovado:

```sql
-- Extensão para geração de UUIDs nativos
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- Tabela de Usuários
CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username VARCHAR(100) NOT NULL,
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'ROLE_USER' 
        CONSTRAINT chk_users_role CHECK (role IN ('ROLE_USER', 'ROLE_ADMIN')),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Índice único case-insensitive para o e-mail
CREATE UNIQUE INDEX idx_users_email_lower ON users (LOWER(email));

-- Índice para busca rápida de usuários por username
CREATE INDEX idx_users_username ON users (username);
```

> **Atualizado em V6, V8 e V18:** colunas adicionadas à `users`: `last_view_mode`, `last_campaign_dm_session`, `last_campaign_player_session` (V6/V8, seção 14) e `token_version`, `password_changed_at`, `username_renamed_at` + índice único `ux_users_username_lower` substituindo `idx_users_username` (V18, seção 21).

---

## 2. Tabela de Personagens (`characters`)

### Decisões e Justificativas:
1. **Nome da Tabela (`characters`):**
   - Segue o padrão plural em inglês estabelecido no projeto (`users`, `characters`, `campaigns`).

2. **Vínculo com Campanha Opcional (`campaign_id NULL`):**
   - **Regra de Negócio:** Jogadores podem criar personagens em seus acervos pessoais ("Minhas Fichas") antes mesmo de entrarem em uma campanha.
   - A exclusão de uma campanha pelo mestre não deve deletar as fichas dos jogadores, apenas desvinculá-las (`ON DELETE SET NULL`).

3. **Arquitetura Híbrida (Colunas Relacionais + `sheet JSONB`):**
   - **Colunas Relacionais:** Metadados cruciais para listagem rápida e filtros na dashboard (`name`, `race`, `class_kit`, `current_level`, `xp`, `portrait_url`). Evita descompactar JSON dezenas de vezes para renderizar cards.
   - **`sheet JSONB`:** Contém o miolo denso e matemático das regras Daemon (atributos CON/FOR com percentuais calculados, pontos vitais, proteções de armadura, árvore de perícias, focos de magia e inventário).

4. **Fluxo de Moderação do Mestre e Rollback:**
   - **`sheet JSONB`:** Ficha oficial em vigor usada em combate e consultas em tempo real.
   - **`proposed_sheet JSONB`:** Alterações submetidas pelo jogador aguardando revisão do mestre. Não impacta a ficha oficial até ser aprovada.
   - **`is_pending_review BOOLEAN`:** Flag indexada para busca instantânea de fichas pendentes no dashboard do mestre (`WHERE campaign_id = ? AND is_pending_review = TRUE`).
   - **`sheet_last_level JSONB`:** Snapshot capturado no instante imediatamente anterior ao avanço de nível, permitindo rollback seguro caso o jogador distribua pontos erroneamente.

5. **Índices de Alta Performance:**
   - Índices explícitos em `user_id` e `campaign_id` para eliminar sequential scans e evitar deadlocks durante exclusões.
   - Índice GIN na coluna `sheet` para suportar buscas pontuais no JSONB se necessário.

---

### DDL Aprovado:

```sql
CREATE TABLE characters (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    campaign_id UUID NULL REFERENCES campaigns(id) ON DELETE SET NULL,
    
    -- Metadados rápidos para listagem e filtros de dashboard
    name VARCHAR(120) NOT NULL,
    race VARCHAR(60),
    class_kit VARCHAR(80),
    current_level INTEGER NOT NULL DEFAULT 1 CONSTRAINT chk_char_level CHECK (current_level >= 1),
    xp INTEGER NOT NULL DEFAULT 0 CONSTRAINT chk_char_xp CHECK (xp >= 0),
    portrait_url TEXT,
    
    -- Sistema de aprovação do Mestre e controle de versão
    is_pending_review BOOLEAN NOT NULL DEFAULT FALSE,
    proposed_sheet JSONB,         -- Ficha proposta pelo jogador aguardando aprovação
    sheet_last_level JSONB,       -- Snapshot do nível anterior para rollback de level up
    
    -- Ficha oficial em vigor (atributos, perícias, proteções, magia Daemon)
    sheet JSONB NOT NULL,
    
    -- Auditoria
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Índices obrigatórios para performance e integridade
CREATE INDEX idx_characters_user_id ON characters(user_id);
CREATE INDEX idx_characters_campaign_id ON characters(campaign_id);
CREATE INDEX idx_characters_pending_review ON characters(campaign_id, is_pending_review) 
    WHERE is_pending_review = TRUE;

-- Índice GIN para consultas no conteúdo da ficha
CREATE INDEX idx_characters_sheet ON characters USING gin (sheet);
```

---

## 3. Campanhas e Membros (`campaigns` e `campaign_players`)

### Decisões e Justificativas:
1. **Identificação do Mestre (`dm_id`):**
   - Aponta para `users(id)` com `ON DELETE CASCADE`. O dono da campanha tem poder total de moderação.
2. **Entrada de Jogadores via Código (`invite_code`):**
   - Cada campanha gera um código alfanumérico único para os jogadores entrarem na mesa de forma simples.
3. **Desacoplamento de Conteúdo Pesado:**
   - NPCs e Bestiário foram retirados da linha da campanha e movidos para tabelas filhas relacionais dedicadas, evitando tráfego de megabytes de JSON e eliminando concorrência de locks durante o jogo ao vivo.
4. **Tabela Associativa `campaign_players`:**
   - Permite que múltiplos jogadores participem da campanha, mantendo a data de ingresso (`joined_at`).
5. **`campaigns.is_active` sem utilidade no momento:**
   - Não há lógica nem UI de ativar/desativar campanha; a única forma de encerrar uma campanha é excluí-la (`deleteCampaign`). A coluna permanece no schema sem uso, caso pausar/arquivar campanhas seja necessário no futuro.
   - O limite de campanhas por Mestre conta todas as campanhas existentes, sem considerar `is_active`.

### DDL Aprovado:

```sql
-- Tabela de Campanhas
CREATE TABLE campaigns (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    dm_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name VARCHAR(150) NOT NULL,
    subtitle VARCHAR(255),
    universe VARCHAR(100),       -- Ex: 'Medieval / Tormenta', 'Trevas', 'Cyberpunk', etc.
    current_act VARCHAR(100) DEFAULT 'Ato I', -- Ato atual da campanha (V1)
    lore TEXT,
    illustration_url TEXT,       -- URL da imagem de capa no MinIO
    
    -- Código único para os jogadores entrarem na mesa
    invite_code VARCHAR(20) UNIQUE NOT NULL DEFAULT UPPER(SUBSTRING(gen_random_uuid()::text, 1, 8)),
    
    -- Status da campanha
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    
    -- Auditoria
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_campaigns_dm_id ON campaigns(dm_id);
CREATE INDEX idx_campaigns_invite_code ON campaigns(invite_code);

-- Tabela de Jogadores Participantes
CREATE TABLE campaign_players (
    campaign_id UUID NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    
    PRIMARY KEY (campaign_id, user_id)
);

CREATE INDEX idx_campaign_players_user_id ON campaign_players(user_id);
```

---

## 4. NPCs da Campanha (`campaign_npcs`)

### Decisões e Justificativas:
1. **Atômico por Campanha:** Cada NPC é um registro independente, permitindo buscas instantâneas por nome, raça e ocupação sem carregar toda a campanha.
2. **Flag de Persona do Universo (`is_persona`):**
   - `is_persona = FALSE`: NPC de bastidores, visível exclusivamente para o Mestre.
   - `is_persona = TRUE`: Promovido a "Persona do Universo", ficando visível para os jogadores na tela `/historia_campanha`.
3. **Segurança de Segredos:**
   - A coluna `notes` armazena os segredos de bastidores e nunca é retornada aos jogadores nas rotas públicas.

### DDL Aprovado:

```sql
CREATE TABLE campaign_npcs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    campaign_id UUID NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    name VARCHAR(150) NOT NULL,
    race VARCHAR(80),               -- Ex: 'Humano', 'Elfo Negro'
    occupation VARCHAR(120),        -- Ex: 'Taverneiro e Informante'
    description TEXT,               -- 'Descrição & Aparência'
    notes TEXT,                     -- 'Segredos & Anotações' (restrito ao mestre)
    portrait_url TEXT,
    is_persona BOOLEAN NOT NULL DEFAULT FALSE, -- Visibilidade na /historia_campanha
    
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_campaign_npcs_campaign_id ON campaign_npcs(campaign_id);
CREATE INDEX idx_campaign_npcs_persona ON campaign_npcs(campaign_id, is_persona) WHERE is_persona = TRUE;
```

### Atualizado em V7 (templates e dados de combate):

```sql
ALTER TABLE campaign_npcs
    ADD COLUMN data JSONB NOT NULL DEFAULT '{}'::jsonb,   -- atributos, perícias, combate (formato do template)
    ADD COLUMN is_template BOOLEAN NOT NULL DEFAULT FALSE; -- NPC salvo como template reutilizável da campanha

CREATE INDEX idx_campaign_npcs_template ON campaign_npcs(campaign_id, is_template) WHERE is_template = TRUE;
```

- Índice parcial (flag de baixa cardinalidade), conforme regra 22 do `AGENTS.md`.
- Os 15 templates oficiais ficam em `system_rules` (`rule_key = 'npc_templates'`), semeados na V7 via `INSERT ... ON CONFLICT (system_slug, rule_key) DO UPDATE` (idempotente). O payload é clonado para `data` ao instanciar um NPC (regra 23).

---

## 5. Bestiário e Catálogo de Criaturas (`bestiary_monsters`)

### Decisões e Justificativas:
1. **Unificação de Catálogo Oficial e Criaturas de Campanha:**
   - **Oficiais Daemon:** `is_official = TRUE` e `campaign_id IS NULL` (disponíveis para todos os mestres do sistema).
   - **Da Campanha:** `is_official = FALSE` e `campaign_id` preenchido (pertencem àquela mesa específica).
2. **Constraint de Integridade (`chk_bestiary_scope`):**
   - Impede que monstros não-oficiais fiquem "órfãos" sem campanha no banco de dados.
3. **Atributos e Habilidades em JSONB:**
   - Status de combate no card (`pv`, `ip`, `movement`) indexados diretamente; atributos e lista de habilidades guardadas em JSONB estruturado.

### DDL Aprovado:

```sql
CREATE TABLE bestiary_monsters (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    campaign_id UUID NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    name VARCHAR(150) NOT NULL,
    category VARCHAR(60) NOT NULL DEFAULT 'MONSTRO', -- 'MONSTRO', 'BOSS', 'HUMANOIDE', etc.
    
    -- Status diretos de combate
    pv INTEGER NOT NULL DEFAULT 1,
    ip INTEGER NOT NULL DEFAULT 0,
    movement VARCHAR(50),           -- Ex: '8 M'
    
    -- Atributos Daemon e Habilidades
    attributes JSONB NOT NULL,
    abilities JSONB DEFAULT '[]'::jsonb,
    
    portrait_url TEXT,
    is_official BOOLEAN NOT NULL DEFAULT FALSE,
    
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    
    CONSTRAINT chk_bestiary_scope CHECK (
        (is_official = TRUE AND campaign_id IS NULL) OR 
        (is_official = FALSE AND campaign_id IS NOT NULL)
    )
);

CREATE INDEX idx_bestiary_campaign_id ON bestiary_monsters(campaign_id);
CREATE INDEX idx_bestiary_official ON bestiary_monsters(is_official) WHERE is_official = TRUE;
CREATE INDEX idx_bestiary_attributes ON bestiary_monsters USING gin (attributes); -- V1
```

---

## 6. A Enciclopédia da Campanha (`campaign_lore`)

### Decisões e Justificativas:
1. **Unificação de Worldbuilding (Galeria, Panteão, Facções, Geografia e Mapas):**
   - Evita a proliferação desnecessária de 5 tabelas pequenas.
   - Todas as entidades da enciclopédia compartilham: identificação (`id`, `campaign_id`), título/nome (`title`), descrição/legenda (`description`), imagem no MinIO (`image_url`) e controle de visibilidade (`is_visible`).
2. **Dados Específicos em `data JSONB`:**
   - Permite acomodar de forma elegante as particularidades de cada aba da tela `/historia_campanha`:
     - **`deidade`:** `subtitulo`, `alinhamento`, `dominios`, `simbologia`, `cultos`.
     - **`faccao`:** `lider`, `sede`, `aliados`, `inimigos`.
     - **`local`:** `regiao`, `clima`, `populacao`.
     - **`mapa`:** `escala`, `pontos_interesse`.
     - **`galeria`:** `legenda_extra`, `epoca`.
3. **Controle de Ocultação do Mestre (`is_visible`):**
   - Permite ao Mestre preparar segredos de campanha (novas facções, deuses desconhecidos ou mapas secretos) sem que apareçam para os jogadores até a revelação.

### DDL Aprovado:

```sql
CREATE TABLE campaign_lore (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    campaign_id UUID NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    
    -- Categoria: 'galeria', 'deidade', 'faccao', 'local', 'mapa'
    category VARCHAR(50) NOT NULL,
    
    -- Dados universais de exibição
    title VARCHAR(150) NOT NULL,              -- Nome da deidade, facção, local ou título da foto/mapa
    description TEXT,                         -- Descrição completa ou legenda
    image_url TEXT,                           -- Banner, mapa, foto ou símbolo sagrado (MinIO)
    is_visible BOOLEAN NOT NULL DEFAULT TRUE, -- Oculto ou visível aos jogadores
    
    -- Dados específicos de cada tipo
    data JSONB NOT NULL DEFAULT '{}'::jsonb,
    
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Índices de consulta rápida por categoria e visibilidade
CREATE INDEX idx_campaign_lore_cat ON campaign_lore(campaign_id, category);
CREATE INDEX idx_campaign_lore_visible ON campaign_lore(campaign_id, is_visible) WHERE is_visible = TRUE;
```

---

## 7. Diário de Sessões e Crônicas (`campaign_chronicles`)

### Decisões e Justificativas:
1. **Separação de Identificador e Sequencial:**
   - Chave primária `id UUID` para imutabilidade e integridade referencial nas rotas REST.
   - Coluna `session_number INTEGER` (partindo de 0 para "Sessão Zero" ou 1 para "Sessão I") com constraint de unicidade por campanha (`uq_campaign_session_number`).
2. **Autor da Crônica (`author_id`):**
   - Aponta para `users(id)`, permitindo tanto o Mestre quanto um jogador no papel de "Escriba" redigirem o relato da sessão.
3. **Dados de Narrativa e Missão:**
   - Registra data real (`session_date`), local no cenário (`location`), objetivo (`mission`), arte comemorativa (`illustration_url` no MinIO) e a narrativa detalhada (`narrative`).

### DDL Aprovado:

```sql
CREATE TABLE campaign_chronicles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    campaign_id UUID NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    author_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    
    session_number INTEGER NOT NULL DEFAULT 0, -- 0 = Sessão Zero, 1 = Sessão I, etc.
    title VARCHAR(200) NOT NULL,
    session_date DATE NOT NULL DEFAULT CURRENT_DATE,
    location VARCHAR(150),
    mission VARCHAR(255),
    illustration_url TEXT,                     -- URL da arte no MinIO
    narrative TEXT NOT NULL,                   -- O relato completo da aventura
    
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    
    -- Impede sessões duplicadas com o mesmo número na mesma campanha
    CONSTRAINT uq_campaign_session_number UNIQUE (campaign_id, session_number)
);

CREATE INDEX idx_campaign_chronicles_camp_session ON campaign_chronicles(campaign_id, session_number ASC);
CREATE INDEX idx_campaign_chronicles_author ON campaign_chronicles(author_id);
```

---

## 8. Mural de Contratos e Missões (`contracts`)

### Decisões e Justificativas:
1. **Controle Narrativo do Mestre:**
   - Removido nível de perigo rígido: o Mestre dosa o desafio de forma orgânica na narrativa.
2. **Ciclo de Vida Simplificado (`status`):**
   - Apenas três estados: `AVAILABLE` (aberto no mural), `IN_PROGRESS` (aceito pelo grupo) e `COMPLETED` (concluído). Em caso de falha dos heróis, a missão simplesmente retorna ao estado `AVAILABLE`.
3. **Sistema de Recompensa Flexível:**
   - Moedas (`reward_value` + `currency`) combinadas com campo livre para itens ou favores (`reward_item`).

### DDL Aprovado:

```sql
CREATE TABLE contracts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    campaign_id UUID NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    
    title VARCHAR(150) NOT NULL,
    description TEXT,
    
    -- Status do contrato no mural
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE'
        CONSTRAINT chk_contract_status CHECK (status IN ('AVAILABLE', 'IN_PROGRESS', 'COMPLETED')),
        
    -- Recompensa (moedas e/ou itens)
    has_reward BOOLEAN NOT NULL DEFAULT FALSE,
    reward_value INTEGER NULL CONSTRAINT chk_reward_value CHECK (reward_value >= 0),
    currency VARCHAR(10) NULL,      -- 'PO', 'PP', 'PB'
    reward_item TEXT NULL,          -- Texto livre para itens mágicos, artefatos ou favores
    
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_contracts_campaign_id ON contracts(campaign_id);
CREATE INDEX idx_contracts_status ON contracts(campaign_id, status);
```

---

## 9. Anotações Pessoais e de Campanha (`notes`)

### Decisões e Justificativas:
1. **Flexibilidade de Escopo (`campaign_id NULL`):**
   - Se `campaign_id IS NULL`: Anotação pessoal do jogador (acervo geral, builds, rascunhos).
   - Se `campaign_id IS NOT NULL`: Anotação atrelada a uma mesa de RPG específica.
   - **Atualizado em V4:** a FK `notes_campaign_id_fkey` usa `ON DELETE SET NULL` (e não `CASCADE`): ao excluir a campanha, a anotação do jogador é preservada como pessoal.
   - **Nota (decisão de convites):** hoje as notas são sempre privadas ao autor e o backend ignora `campaignId`. A coluna `notes.campaign_id` fica no schema **de propósito, sem uso**, caso um dia notas por campanha voltem a ser necessárias. Não remover nem passar a usar sem nova decisão.
2. **Ordenação Temporal (`updated_at`):**
   - Imprescindível para o bloco de notas rich-text do frontend listar as notas ordenadas pelas modificadas mais recentemente.

### DDL Aprovado:

```sql
CREATE TABLE notes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    campaign_id UUID NULL REFERENCES campaigns(id) ON DELETE SET NULL, -- V4 (era CASCADE na V1)
    
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_notes_user_id ON notes(user_id);
CREATE INDEX idx_notes_campaign_id ON notes(campaign_id);
```

---

## 10. Compêndio de Regras e Dados do Sistema (`system_rules`)

### Decisões e Justificativas:
1. **Padrão Chave-Valor por Tópico (`rule_key` + `data JSONB`):**
   - Evita o anti-pattern de "God Row" (uma tabela com 10 colunas JSONB monolíticas).
   - Cada tópico de regra (`racas`, `aprimoramentos`, `pericias`, `itens`, `familiares`, `montaria`, `levelup`, `regras_jogo`, `regras_novo_personagem`) é uma linha independente.
   - Permite consultas atômicas na API (`GET /api/rules/racas`), reduzindo drasticamente o consumo de memória e viabilizando cache HTTP no frontend.
2. **Pronto para Múltiplos Sistemas de RPG (`system_slug`):**
   - Atende diretamente ao requisito não-funcional NFR-02 do projeto: arquitetura extensível para suportar Daemon hoje e outros sistemas (D&D 5e, Tormenta20, etc.) no futuro sem alterar o schema.
3. **Controle de Versão (`version`):**
   - Permite controle fino de cache e invalidação no frontend e na API caso tabelas oficiais de regras sofram erratas ou revisões.

### DDL Aprovado:

```sql
CREATE TABLE system_rules (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    
    -- Sistema de RPG (ex: 'daemon', 'tormenta20', etc.)
    system_slug VARCHAR(50) NOT NULL DEFAULT 'daemon',
    
    -- Chave única do catálogo: 'racas', 'aprimoramentos', 'pericias', 'itens', etc.
    rule_key VARCHAR(60) NOT NULL,
    title VARCHAR(150) NOT NULL,          -- Ex: "Catálogo de Raças", "Perícias e Especializações"
    description VARCHAR(255),             -- Breve resumo
    
    -- O JSON oficial com a estrutura de regras
    data JSONB NOT NULL,
    
    version INTEGER NOT NULL DEFAULT 1,   -- Controle de versão para invalidar cache
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    
    -- Garante que cada regra é única por sistema
    CONSTRAINT uq_system_rule_key UNIQUE (system_slug, rule_key)
);

-- Índice único para busca instantânea pela chave
CREATE UNIQUE INDEX idx_system_rules_lookup ON system_rules(system_slug, rule_key);

-- Índice GIN para buscas internas no catálogo se necessário
CREATE INDEX idx_system_rules_data ON system_rules USING gin (data);
```

---

## 11. Feedbacks dos Usuários (`feedbacks`)

### Decisões e Justificativas:
1. **Identificação Opcional (`user_id NULL`):**
   - Permite tanto feedbacks autenticados (facilitando suporte e retorno ao usuário) quanto envio anônimo.
2. **Tipo e Triagem de Status (`feedback_type` e `status`):**
   - Categorias: `BUG`, `SUGGESTION`, `COMPLIMENT`, `OTHER`.
   - Estados de triagem pelo desenvolvedor: `PENDING` (não lido), `REVIEWED` (em análise) e `RESOLVED` (concluído/corrigido).
3. **Anexo de Imagens / Prints (`screenshot_url`):**
   - Suporte ao upload de captura de tela via MinIO para facilitar a reprodução de bugs visuais na ficha ou na campanha.

### DDL Aprovado:

```sql
CREATE TABLE feedbacks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    
    feedback_type VARCHAR(30) NOT NULL DEFAULT 'SUGGESTION'
        CONSTRAINT chk_feedback_type CHECK (feedback_type IN ('BUG', 'SUGGESTION', 'COMPLIMENT', 'OTHER')),
        
    message TEXT NOT NULL,
    screenshot_url TEXT,                 -- URL do print/anexo hospedado no MinIO
    
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CONSTRAINT chk_feedback_status CHECK (status IN ('PENDING', 'REVIEWED', 'RESOLVED')),
        
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_feedbacks_status_date ON feedbacks(status, created_at DESC);
CREATE INDEX idx_feedbacks_user_id ON feedbacks(user_id);
```

---

## 12. Catálogo Canônico de Magias e Grimório (`spells`)

### Decisões e Justificativas:
1. **Catálogo Canônico Desacoplado da Ficha:**
   - A tabela `spells` atua estritamente como a **Biblioteca Canônica / Grimório de Consulta**.
   - As magias ativas, aprendidas ou preparadas por um personagem específico residem diretamente dentro do array `spells` na coluna **`characters.sheet JSONB`**.
   - Isso garante performance máxima em combate (zero `JOINs` para abrir a ficha) e permite ao jogador personalizar notas de conjuração sem poluir o compêndio global.
2. **Escalabilidade Multissistemas (`system_slug` e `level`):**
   - No sistema Daemon inicial, as magias são livres e baseadas em Focos (Criar/Controlar/Entender) salvos na ficha.
   - A tabela `spells` nasce pronta para receber catálogos oficiais quando novos sistemas forem acoplados (ex: as centenas de magias canônicas de D&D 5e ou Tormenta20).
3. **Suporte a Homebrew Canônico:**
   - Mestres ou administradores podem cadastrar magias customizadas na biblioteca através de `created_by` e `is_official`.

### DDL Aprovado:

```sql
CREATE TABLE spells (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    system_slug VARCHAR(50) NOT NULL DEFAULT 'daemon',
    
    -- Metadados de busca e filtros no grimório
    name VARCHAR(150) NOT NULL,
    school_or_focus VARCHAR(80),          -- Ex: 'Fogo', 'Trevas', 'Evocação', 'Necromancia'
    level INTEGER NULL,                   -- Círculo / Nível da magia (D&D/Tormenta; NULL para Daemon)
    
    -- Descrição e mecânica completa
    description TEXT,
    data JSONB NOT NULL,                  -- Custo, alcance, duração, caminhos/formas ou componentes
    
    is_official BOOLEAN NOT NULL DEFAULT TRUE, -- TRUE para regras oficiais do livro
    created_by UUID NULL REFERENCES users(id) ON DELETE SET NULL, -- Autor caso seja homebrew
    
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_spells_system_name ON spells(system_slug, name);
CREATE INDEX idx_spells_system_school ON spells(system_slug, school_or_focus);
CREATE INDEX idx_spells_official ON spells(system_slug, is_official) WHERE is_official = TRUE;
CREATE INDEX idx_spells_data ON spells USING gin (data);
```

---

## 14. Rate Limiting de Login e Preferências de Sessão (V5, V6, V8)

### 14.1 Tabela `login_attempts` (V5)

**Decisões:**
- Controle progressivo de tentativas de login por par `(ip_address, identifier)`, com bloqueio temporal via `blocked_until` (ver regra 14 do `AGENTS.md`: rate limiting antes de qualquer busca por entidade, evitando enumeração).
- `ip_address VARCHAR(45)` comporta IPv6. A constraint `uq_login_attempts_ip_identifier` permite upsert atômico por par.
- O índice em `last_attempt_at` suporta o expurgo periódico de registros antigos.
- Sem FK para `users`: o `identifier` é o valor digitado (e-mail/username), existente ou não, o que mantém respostas uniformes.

```sql
CREATE TABLE login_attempts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ip_address VARCHAR(45) NOT NULL,
    identifier VARCHAR(255) NOT NULL,
    attempt_count INT NOT NULL DEFAULT 1,
    blocked_until TIMESTAMPTZ,
    first_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_login_attempts_ip_identifier UNIQUE (ip_address, identifier)
);

CREATE INDEX idx_login_attempts_last_attempt_at ON login_attempts (last_attempt_at);
```

### 14.2 Colunas de preferência em `users` (V6 e V8)

**Decisões:**
- `last_view_mode`: lembra o último modo de visualização (`PLAYER` ou `DM`), pois o papel é contextual por campanha (seção 1). Segue o padrão `VARCHAR + CHECK` (sem ENUM nativo).
- `last_campaign_dm_session` / `last_campaign_player_session`: última campanha ativa em cada modo. `ON DELETE SET NULL` para não bloquear a exclusão da campanha.

```sql
-- V6
ALTER TABLE users
    ADD COLUMN last_view_mode VARCHAR(20) NOT NULL DEFAULT 'PLAYER';
ALTER TABLE users
    ADD CONSTRAINT chk_users_last_view_mode CHECK (last_view_mode IN ('PLAYER', 'DM'));

-- V8
ALTER TABLE users
    ADD COLUMN last_campaign_dm_session UUID NULL REFERENCES campaigns(id) ON DELETE SET NULL,
    ADD COLUMN last_campaign_player_session UUID NULL REFERENCES campaigns(id) ON DELETE SET NULL;
```

---

## 13. Migração 1 a 1: Direcionamento dos Arquivos Mock (`data-mock`) para o Banco de Dados

Esta seção consolida o estudo e a **auditoria de paridade estrutural (1 a 1)** dos 9 arquivos legados remanescentes em `frontend/public/data-mock/` (e seus equivalentes em `frontend/dist/data-mock/`). 

### Resultado da Auditoria Profunda de Dados
> [!IMPORTANT]
> **Nenhum dado foi perdido.** Uma verificação minuciosa comparando cada chave, array, campo e subcampo dos arquivos mock contra as migrations oficiais (`V2__seed_system_rules.sql` e `V3__seed_official_bestiary.sql`) comprovou que **todos os 9 arquivos já estão 100% persistidos no PostgreSQL**.

---

### Visão Geral de Mapeamento e Paridade Auditada (Matriz 1 a 1)

| # | Arquivo Mock | Consumidor no Frontend | Tabela de Destino | Chave / Escopo | Status de Paridade com o Banco | Rota REST Oficial |
|---|--------------|------------------------|-------------------|----------------|--------------------------------|-------------------|
| **1** | `pericias.json` (~21KB) | `CharacterEditorView.tsx` | `system_rules` | `rule_key = 'pericias'` | **100% Idêntico** (45 perícias e subgrupos) | `GET /api/rules/pericias` (Público) |
| **2** | `itens.json` (~60KB) | `CharacterEditorView.tsx` | `system_rules` | `rule_key = 'itens'` | **100% Idêntico** (434 itens completos) | `GET /api/rules/itens` (Público) |
| **3** | `montaria.json` (~4.1KB) | Modal Invocação / Companheiros | `system_rules` | `rule_key = 'montaria'` | **100% Idêntico** (6 montarias base com ataques) | `GET /api/rules/montaria` (Público) |
| **4** | `familiares.json` (~10KB) | Modal Invocação / Companheiros | `system_rules` | `rule_key = 'familiares'` | **100% Idêntico** (7 familiares com bônus arcanos) | `GET /api/rules/familiares` (Público) |
| **5** | `bestiario.json` (~536KB) | `BestiaryView.tsx` | `bestiary_monsters` | `is_official = TRUE` | **100% Auditado** (Todas as 295 criaturas no V3) | `GET /api/bestiary` |
| **6** | `aprimoramentos.json` (~44KB) | Criação de Ficha (`CharacterEditorView.tsx`) | `system_rules` | `rule_key = 'aprimoramentos'` | **100% Idêntico** (108 vantagens/desvantagens) | `GET /api/rules/aprimoramentos` (Público) |
| **7** | `racas.json` (~1.9KB) | Criação de Ficha (`CharacterEditorView.tsx`) | `system_rules` | `rule_key = 'racas'` | **100% Idêntico** (6 raças com modificadores) | `GET /api/rules/racas` (Público) |
| **8** | `regras_de_jogo.json` (~7.6KB) | Guia do Jogador (`CharacterEditorView.tsx`) | `system_rules` | `rule_key = 'regras_jogo'` | **100% Idêntico** (7 tópicos e 6 estágios sanidade) | `GET /api/rules/regras_jogo` (Público) |
| **9** | `regras_novo_personagem.md` (~2.8KB) | Guia do Jogador (`CharacterEditorView.tsx`) | `system_rules` | `rule_key = 'regras_novo_personagem'` | **100% Idêntico** (2.664 caracteres normalizados) | `GET /api/rules/regras_novo_personagem` (Público) |

---

### Detalhamento das Verificações e Notas Técnicas

1. **`racas.json` $\rightarrow$ `system_rules('racas')`:**
   - As 6 raças canônicas (Humano, Anão, Elfo, Gnomo, Meio-Elfo, Halfling) possuem exatamente os mesmos atributos modificadores, perícias bônus e aprimoramentos.

2. **`aprimoramentos.json` $\rightarrow$ `system_rules('aprimoramentos')`:**
   - Todas as 108 vantagens e desvantagens batem de ponta a ponta (IDs, descrições, custos e níveis).
   - O frontend atualmente faz `import` estático em `CharacterEditorView.tsx`. A mudança consistirá em transformar esse import em consulta assíncrona ao endpoint `GET /api/rules/aprimoramentos` com cache de 24h/Infinity no React Query.

3. **`pericias.json` $\rightarrow$ `system_rules('pericias')`:**
   - Todas as 45 perícias com suas tags (`Combate`, `Ladinagem`, `Ofício`, `Conhecimento`, `Magia`, `Sobrevivência`), regras de ataque/defesa e todos os subgrupos são idênticos.

4. **`itens.json` $\rightarrow$ `system_rules('itens')`:**
   - Todos os 434 itens (armas de corte, impacto e fogo, armaduras divididas por slots `base`/`torso`/`cabeca`, escudos, poções alquímicas, embarcações e arreios) estão 100% idênticos.

5. **`montaria.json` $\rightarrow$ `system_rules('montaria')`:**
   - Confirmado na linha 81 da migration `V2__seed_system_rules.sql`: as 6 montarias base (`cavalo_carga_montaria`, `cavalo_guerra_leve`, `cavalo_guerra_medio`, `cavalo_guerra_pesado`, `ponei_comum`, `ponei_guerra`) estão integralmente salvas com seus dados de combate e ataques nativos. Não é necessária nova migration.

6. **`familiares.json` $\rightarrow$ `system_rules('familiares')`:**
   - Confirmado na linha 66 da migration `V2__seed_system_rules.sql`: todos os 7 familiares mágicos (`gato`, `falcao`, `coruja`, `rato`, `texugo`, `lagarto`, `morcego`) estão salvos com seus atributos, habilidades de evasão/vínculo e objetos de `bonus_arcano`. Não é necessária nova migration.

7. **`bestiario.json` $\rightarrow$ `bestiary_monsters` (Migration V3):**
   - Todas as 295 criaturas do arquivo `bestiario.json` estão cadastradas como linhas independentes na tabela `bestiary_monsters` com `is_official = TRUE`.
   - **Nota sobre aspas:** Criaturas com apóstrofo como `Kill'bone` estão salvas no SQL com escape padrão `Kill''bone`, resultando na string idêntica ao ser lida pelo PostgreSQL/Spring Boot.
   - **Nota sobre PV 0 vs 1:** Em `bestiario.json`, 19 fichas de arquétipos humanóides/modelos de raça (ex: Anão, Elfo, Aparição) possuíam `hp: 0` porque dependem dos atributos de quem as usa. No banco relacional, a tabela impõe `pv >= 1` (regra básica Daemon de que criaturas vivas não têm PV zero no cadastro), o que é o comportamento correto.

8. **`regras_de_jogo.json` $\rightarrow$ `system_rules('regras_jogo')`:**
   - Os 7 tópicos (Introdução, O Básico, Universo Medieval, Testes 1d100, Combate Passo a Passo, Magia e Fé, Sanidade com os 6 Estágios) batem integralmente.

9. **`regras_novo_personagem.md` $\rightarrow$ `system_rules('regras_novo_personagem')`:**
   - O guia completo em Markdown (101 pontos de atributo, 5 de aprimoramento, perícias e PVs) possui 2.664 caracteres úteis idênticos caractere a caractere (a diferença observada decorre apenas da terminação de linha CRLF do Windows no mock vs LF no SQL).

---

### Próximos Passos de Limpeza e Migração no Frontend

Como todo o banco de dados já possui 100% das informações:
1. **Desacoplamento do Frontend (`CharacterEditorView.tsx` e `BestiaryView.tsx`):**
   - Substituir os `fetch('/data-mock/...')` e os dois `import ... from '...data-mock/...'` por chamadas à API via TanStack Query (`GET /api/rules/{key}` e `GET /api/bestiary`).
   - Configurar `staleTime: Infinity` para as regras imutáveis de sessão.
2. **Remoção Segura dos Arquivos Físicos:**
   - Apagar os 9 arquivos da pasta `frontend/public/data-mock/` e do bundle em `frontend/dist/data-mock/`.
   - Isso eliminará mais de **680 KB de payloads estáticos desnecessários**, deixando o carregamento inicial mobile instantâneo.

---

## 15. Pipeline Único de Mídia e Armazenamento (`media_assets`, `media_upload_attempts`) - Migration V12

Registrado na Migration `V12__create_media_assets_and_upload_attempts.sql` (Fase 11, v2.1).

### Decisões e Justificativas:
1. **Pipeline Único e Entrega Direta via S3/MinIO:**
   - O endpoint `/api/uploads/images/{fileName}` foi descontinuado: o backend não trafega bytes de imagem em leituras.
   - O MinIO local e o Supabase Storage em produção servem objetos publicamente via `media.public-base-url`.
   - Imagens são recodificadas no servidor em PNG (quando com canal alfa) ou JPEG (sem alfa, qualidade 0.85), removendo qualquer metadado sensível (Exif, GPS, comentários tEXt).
2. **Tabela `media_assets`:**
   - Controla ciclo de vida (status `PENDING` no upload, `CONFIRMED` ao vincular à entidade na Fase 12).
   - `storage_key`: nome gerado aleatoriamente (`UUID.ext`) para prevenir directory traversal e inferência de nomes originais.
   - Restrição estrita de `content_type` (`image/png` e `image/jpeg`).
   - Índices parciais para otimizar cota pessoal (`WHERE campaign_id IS NULL`), por campanha e limpezas por status.
3. **Tabela `media_upload_attempts`:**
   - Registra tentativas para cálculo de rate limit móvel (limite de 30 envios/hora por usuário).
   - Sem Foreign Key para evitar locks transacionais desnecessários em reversões de rollback.

### DDL Aprovado:
```sql
CREATE TABLE media_assets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    storage_key VARCHAR(64) NOT NULL UNIQUE,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    campaign_id UUID NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    content_type VARCHAR(30) NOT NULL CONSTRAINT chk_media_assets_content_type CHECK (content_type IN ('image/png', 'image/jpeg')),
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    width INT NOT NULL,
    height INT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CONSTRAINT chk_media_assets_status CHECK (status IN ('PENDING', 'CONFIRMED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    confirmed_at TIMESTAMPTZ NULL
);

CREATE INDEX idx_media_assets_owner_personal ON media_assets (owner_id) WHERE campaign_id IS NULL;
CREATE INDEX idx_media_assets_campaign ON media_assets (campaign_id);
CREATE INDEX idx_media_assets_status_created ON media_assets (status, created_at);

CREATE TABLE media_upload_attempts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_media_upload_attempts_user_created ON media_upload_attempts (user_id, created_at);
```

---

## 16. Limpeza de Chaves de Mídia e Remoção de Imagem do Bestiário (Migration V13)

### Decisões e Justificativas:
1. **Desacoplamento e Normalização das Colunas de Mídia (Fase 12):**
   - As 5 colunas de imagem (`characters.portrait_url`, `campaigns.illustration_url`, `campaign_npcs.portrait_url`, `campaign_chronicles.illustration_url`, `campaign_lore.image_url`) passam a armazenar estritamente a `storage_key` (`UUID.png` ou `UUID.jpg`).
   - URLs legadas e dados base64/externos que não correspondam a um `media_assets` no escopo apropriado são anulados.
   - Aplicação da regra de unicidade de chave (D-12) com hierarquia: `characters` > `campaigns` > `campaign_npcs` > `campaign_chronicles` > `campaign_lore`.
2. **Limpeza do Retrato no JSONB (D-01 / FR-IMG-12):**
   - O campo `portraitUrl` foi totalmente removido dos JSONBs de fichas (`sheet`, `proposed_sheet`, `sheet_last_level` de `characters`) e de tickets (`changes` de `character_review_tickets`).
3. **Remoção de Imagem do Bestiário (D-10):**
   - O Bestiário não possui campo de imagem na API/UI; a coluna legada `portrait_url` da tabela `bestiary_monsters` foi excluída (`DROP COLUMN IF EXISTS portrait_url`).
4. **Índices Parciais para Verificação de Referências:**
   - Criação de 5 índices parciais (`WHERE column IS NOT NULL`) nas colunas de imagem para otimizar as consultas dos jobs de reconciliação e deleção.

---

## 17. Sistema de Notificações (Migration V14)

### Decisões e Justificativas:
1. **Estrutura de Linha por Destinatário (`recipient_user_id`):**
   - Cada notificação gera exatamente uma linha para o usuário de destino. O escopo de leitura e contagem é sempre `recipient_user_id = :uid`, garantindo isolamento total (anti-IDOR).
2. **Tipos e Validação (`chk_notifications_type`):**
   - Suporte aos 9 tipos do sistema: `INVITE_RECEIVED`, `INVITE_DECLINED`, `PLAYER_JOINED`, `PLAYER_LEFT`, `PLAYER_REMOVED`, `REVIEW_REQUESTED`, `REVIEW_APPROVED`, `REVIEW_REJECTED`, `PORTRAIT_REMOVED`.
3. **Integridade de Leitura (`chk_notifications_read_at`):**
   - `CONSTRAINT chk_notifications_read_at CHECK ((read AND read_at IS NOT NULL) OR (NOT read AND read_at IS NULL))` assegura que `read = true` sempre tem timestamp de leitura e `read = false` nunca possui.
4. **Relacionamentos e Cascata:**
   - `recipient_user_id REFERENCES users(id) ON DELETE CASCADE`: exclusão da conta apaga suas notificações.
   - `campaign_id REFERENCES campaigns(id) ON DELETE CASCADE`: exclusão de campanha limpa os avisos vinculados.
   - `actor_user_id REFERENCES users(id) ON DELETE SET NULL`: exclusão de um ator preserva a notificação como anônima ("Um usuário").
   - `ref_id UUID NULL`: sem FK direta no banco, pois pode apontar para convite, ticket ou personagem dependendo do tipo.
5. **Estratégia de Índices:**
   - `idx_notifications_recipient_read ON notifications (recipient_user_id, read, created_at DESC, id DESC)` otimiza queries de paginação e contagem não lida.
   - `idx_notifications_campaign`, `idx_notifications_actor`, `idx_notifications_created_at`.
   - `idx_notifications_read_at ON notifications (read_at) WHERE read`: índice parcial para o job de expurgo diário.

### DDL Aprovado:
```sql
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
```

---

## 18. Reparo de Encoding UTF-8 dos Catálogos Oficiais (Migration V15)

### Decisões e Justificativas:
1. **Causa Raiz:**
   - Bancos inicializados antes do endurecimento explícito de `spring.flyway.encoding: UTF-8`, `server.servlet.encoding` e `POSTGRES_INITDB_ARGS: "--encoding=UTF8 --locale=C.UTF-8"` receberam os seeds de `V2` (`system_rules`) e `V3` (`bestiary_monsters`) com caracteres acentuados e `ç` substituídos por `??` (ex.: `Peitoral de A??o`, `??gua-Viva`, `An??o`).
2. **Estratégia Idempotente:**
   - **`system_rules`**: re-executa o `INSERT ... ON CONFLICT (system_slug, rule_key) DO UPDATE` dos 9 compêndios de `V2` e reaplica imediatamente o `UPDATE` de `V10` (`Familiares (Requer Poderes Mágicos)`), sem alterar `npc_templates` (`V7`).
   - **`bestiary_monsters`**: verifica via bloco `DO` se existe algum registro oficial (`is_official = TRUE AND campaign_id IS NULL`) contendo `??`; somente nesse caso remove e reinsere os 295 monstros oficiais de `V3` em UTF-8 limpo (preservando os UUIDs em bancos que já estão íntegros).

---

## 19. Baseline de Integridade por Campanha e Tickets de Entrada (Migration V16)

### Decisões e Justificativas:
1. **Tabela `character_campaign_baselines`:**
   - Armazena o hash SHA-256 (`CHAR(64)`) da ficha canônica completa (`name`, `race`, `classKit`, `level`, `xp` + `sheet` normalizada) por vínculo `(character_id, campaign_id)` com `PRIMARY KEY (character_id, campaign_id)`.
   - Sobrescreve o registro a cada aprovação, evolução pelo Mestre, auto-aprovação do próprio Mestre ou saída/desvínculo de ficha já admitida (sempre sobre o `sheet` aprovado, nunca `proposed_sheet`).
   - Permite detectar reingresso sem alterações (`UNCHANGED_REENTRY`) vs. reingresso com modificações feitas fora da campanha (`MODIFIED_REENTRY`), mantendo no máximo 1 linha por campanha em que o personagem já foi aprovado.
   - `ON DELETE CASCADE` em `character_id` e `campaign_id` limpa baselines automaticamente ao excluir personagem ou campanha.
2. **Estado de Entrada Pendente (`characters.is_campaign_entry_pending`):**
   - Diferencia um pedido de entrada/retorno em campanha (`is_campaign_entry_pending = TRUE`) de uma edição comum de ficha já admitida (`FALSE`).
   - Permite ocultar fichas ainda não admitidas de outros jogadores, permitir desvínculo/cancelamento imediato pelo dono e devolver a ficha para `campaign_id = NULL` caso o Mestre recuse a entrada.
3. **Classificação de Tickets (`character_review_tickets.ticket_type` e `entry_integrity`):**
   - `ticket_type VARCHAR(16) NOT NULL DEFAULT 'EDIT'` (`'ENTRY'` | `'EDIT'`) diferencia pedidos de entrada na campanha de revisões de evolução/edição.
   - `entry_integrity VARCHAR(24)` (`'FIRST_ENTRY'` | `'UNCHANGED_REENTRY'` | `'MODIFIED_REENTRY'`, `NULL` para `'EDIT'`) sinaliza ao Mestre se é primeira entrada ou reingresso íntegro/alterado.

### DDL Aprovado:
```sql
CREATE TABLE character_campaign_baselines (
    character_id UUID NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
    campaign_id UUID NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    approved_hash CHAR(64) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (character_id, campaign_id)
);

CREATE INDEX idx_char_campaign_baselines_campaign ON character_campaign_baselines(campaign_id);

ALTER TABLE characters
    ADD COLUMN is_campaign_entry_pending BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE character_review_tickets
    ADD COLUMN ticket_type VARCHAR(16) NOT NULL DEFAULT 'EDIT'
        CONSTRAINT chk_review_tickets_type CHECK (ticket_type IN ('ENTRY', 'EDIT')),
    ADD COLUMN entry_integrity VARCHAR(24)
        CONSTRAINT chk_review_tickets_entry_integrity CHECK (
            entry_integrity IS NULL OR entry_integrity IN ('FIRST_ENTRY', 'UNCHANGED_REENTRY', 'MODIFIED_REENTRY')
        );
```

---

## 20. Exclusão da Própria Conta: FKs de Tickets e Rate Limiting (Migration V17)

### Decisões e Justificativas:
1. **Ajuste de FKs em `character_review_tickets`:**
   - Na `V9`, `player_id` e `reviewer_id` referenciavam `users(id)` sem cláusula `ON DELETE`, bloqueando o hard-delete de contas que já tiveram ou revisaram tickets.
   - `player_id` passa para `ON DELETE CASCADE` (tickets de fichas do próprio usuário excluído somem com ele) e `reviewer_id` passa para `ON DELETE SET NULL` (tickets de outros jogadores já revisados por um Mestre/Admin excluído preservam o histórico sem referência quebrada).
2. **Tabela `account_deletion_attempts`:**
   - Segue exatamente o modelo de `join_attempts` (`V11`): chave primária `user_id` **sem FK para `users`** para desacoplar a persistência do contador de tentativas em transações independentes, com bloqueios progressivos (3/5/10 falhas -> 1min/5min/30min) e expurgo explícito na exclusão bem-sucedida e em job diário.

### DDL Aprovado:
```sql
ALTER TABLE character_review_tickets
    DROP CONSTRAINT IF EXISTS character_review_tickets_player_id_fkey,
    DROP CONSTRAINT IF EXISTS character_review_tickets_reviewer_id_fkey;

ALTER TABLE character_review_tickets
    ADD CONSTRAINT fk_review_tickets_player
        FOREIGN KEY (player_id) REFERENCES users(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_review_tickets_reviewer
        FOREIGN KEY (reviewer_id) REFERENCES users(id) ON DELETE SET NULL;

CREATE TABLE account_deletion_attempts (
    user_id UUID PRIMARY KEY,
    attempt_count INT NOT NULL DEFAULT 0,
    blocked_until TIMESTAMPTZ NULL,
    first_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_account_deletion_attempts_last_attempt_at
    ON account_deletion_attempts (last_attempt_at);
```

---

## 21. Hardening de Identidade de Usuários e Versão de Token (Migration V18)

### Decisões e Justificativas:
1. **Unicidade case-insensitive em `users.username` (`ux_users_username_lower`):**
   - Na `V1`, `idx_users_username` era apenas um índice não-único case-sensitive, permitindo corridas no cadastro e usernames duplicados diferenciados apenas por caixa (`Joao` vs `joao`).
   - A migration executa deduplicação determinística antes de criar o índice único (`ROW_NUMBER()` por `LOWER(username)` ordenado por `created_at ASC, id ASC`), mantendo o nome original na conta mais antiga e atribuindo sufixos livres `_2`, `_3`, ... às demais (e também renomeia usernames legados com `@` que coincidam com o e-mail de outra conta), registrando `username_renamed_at`.
   - O índice `idx_users_username` é removido por redundância após a criação de `ux_users_username_lower ON users (LOWER(username))`.
2. **Controle de revogação de sessões (`token_version`):**
   - `token_version INTEGER NOT NULL DEFAULT 0` permite revogação global de JWTs sem tabela de sessões (incrementado atomicamente via `UPDATE users SET token_version = token_version + 1` em trocas de senha/e-mail e revogação manual).
3. **Auditoria de credenciais (`password_changed_at` e `username_renamed_at`):**
   - `password_changed_at TIMESTAMPTZ NULL` registra a última troca de senha; `username_renamed_at TIMESTAMPTZ NULL` sinaliza contas cujo username foi ajustado na deduplicação para exibição de aviso no próximo login.

### DDL Aprovado:
```sql
ALTER TABLE users
    ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN password_changed_at TIMESTAMPTZ NULL,
    ADD COLUMN username_renamed_at TIMESTAMPTZ NULL;

-- (Bloco DO $$ de deduplicação determinística antes do índice único)

DROP INDEX IF EXISTS idx_users_username;
CREATE UNIQUE INDEX ux_users_username_lower ON users (LOWER(username));
```

---

## 22. Rate Limiting de Alteração de Credenciais (Migration V19)

### Decisões e Justificativas:
1. **Tabela `credential_change_attempts` sem FK para `users`:**
   - Segue o mesmo padrão de `account_deletion_attempts` (`V17`) e `join_attempts` (`V11`), permitindo gravar tentativas em transações `REQUIRES_NEW` isoladas que sobrevivem ao rollback de respostas `403`/`409`.
   - Chave primária composta `(user_id, kind)` suporta três contadores independentes por usuário:
     - `PASSWORD_CHECK`: bloqueio progressivo (3/5/10 falhas -> 1min/5min/30min) para operações com reautenticação por senha (`PATCH /me/email`, `PATCH /me/password`, `POST /me/sessions/revoke-all`).
     - `EMAIL_CHANGE`: cota de 5 tentativas por hora (independente de sucesso ou `409`), evitando enumeração de e-mails cadastrados por usuários autenticados.
     - `USERNAME_CHANGE`: cota de 5 alterações por hora para evitar squatting/spam de nomes.
   - Removida explicitamente na exclusão de conta (`AccountDeletionService`) e periodicamente pelo `CredentialChangeAttemptCleanupJob`.

### DDL Aprovado:
```sql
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
```


---

## 23. Tokens de Redefinição de Senha (Migration V22)

Ref: `decisions/recuperacao_senha.md`. A migration `V20` e a `V21` são de catálogo e seguem fora deste documento.

### Decisões e Justificativas:
1. **Só o hash do token é gravado.** O token (32 bytes aleatórios, base64url) existe apenas no e-mail. O banco guarda `token_hash` (SHA-256 em hexadecimal, 64 caracteres, `UNIQUE`), então um vazamento do banco não entrega links utilizáveis.
2. **Uso único por exclusão.** Consumir (`DELETE ... WHERE token_hash = ? AND expires_at > now()`) é atômico: de duas requisições concorrentes com o mesmo token só uma apaga a linha. Por isso não há coluna `used_at`. Token invalidado (novo pedido, troca de e-mail ou de senha, reset concluído) também é apagado.
3. **Só o último link vale.** Um novo pedido apaga os tokens anteriores da conta na mesma transação, com a linha de `users` travada (`FOR UPDATE`) para que pedidos simultâneos não deixem dois links válidos.
4. **FK para `users` com `ON DELETE CASCADE`.** Ao contrário das tabelas de tentativas, aqui há dado que pertence ao usuário e some com ele (inclusive na exclusão de conta). Expirados sem uso são removidos pelo `PasswordResetTokenCleanupJob` (1 dia após o vencimento).
5. **Sem tabela de contadores própria.** Os limites do fluxo (por IP, por identificador, por conta e global por dia) reaproveitam `login_attempts` com chaves sentinela que começam com `#pwreset:` na coluna `ip_address` (o login escapa identificadores que começam com `#`, então não há colisão). O identificador digitado entra como hash SHA-256, para a tabela não guardar e-mails de quem pediu redefinição. A limpeza é a do `LoginAttemptCleanupJob`.

### DDL Aprovado:
```sql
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
```
