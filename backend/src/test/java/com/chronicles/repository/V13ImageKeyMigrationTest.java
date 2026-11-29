package com.chronicles.repository;

import com.chronicles.service.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class V13ImageKeyMigrationTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private FileStorageService fileStorageService;

    private final String runId = UUID.randomUUID().toString().substring(0, 8);

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM campaign_lore WHERE title LIKE ?", "Test Lore " + runId + "%");
        jdbcTemplate.update("DELETE FROM campaign_chronicles WHERE title LIKE ?", "Test Chron " + runId + "%");
        jdbcTemplate.update("DELETE FROM campaign_npcs WHERE name LIKE ?", "Test NPC " + runId + "%");
        jdbcTemplate.update("DELETE FROM character_review_tickets WHERE character_id IN (SELECT id FROM characters WHERE name LIKE ?)", "Test Char " + runId + "%");
        jdbcTemplate.update("DELETE FROM characters WHERE name LIKE ?", "Test Char " + runId + "%");
        jdbcTemplate.update("DELETE FROM campaigns WHERE name LIKE ?", "Test Camp " + runId + "%");
        jdbcTemplate.update("DELETE FROM media_assets WHERE storage_key LIKE ?", runId + "%");
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE ?", "%" + runId + "@test.com");
    }

    @Test
    @DisplayName("V13 migration cleans JSONBs, scopes keys, deduplicates across entities, confirms assets and drops bestiary column")
    void shouldExecuteV13MigrationIdempotently() throws Exception {
        // 1. Setup users
        UUID user1Id = UUID.randomUUID();
        UUID user2Id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO users (id, username, email, password_hash, role, is_active) VALUES (?, ?, ?, 'hash', 'ROLE_USER', true)",
                user1Id, "u1_" + runId, "u1_" + runId + "@test.com");
        jdbcTemplate.update("INSERT INTO users (id, username, email, password_hash, role, is_active) VALUES (?, ?, ?, 'hash', 'ROLE_USER', true)",
                user2Id, "u2_" + runId, "u2_" + runId + "@test.com");

        // 2. Setup campaign
        UUID campaignId = UUID.randomUUID();
        UUID otherCampaignId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO campaigns (id, dm_id, name, invite_code) VALUES (?, ?, ?, ?)",
                campaignId, user1Id, "Test Camp " + runId, "INV1_" + runId);
        jdbcTemplate.update("INSERT INTO campaigns (id, dm_id, name, invite_code) VALUES (?, ?, ?, ?)",
                otherCampaignId, user2Id, "Test Camp Other " + runId, "INV2_" + runId);

        // 3. Setup assets
        String validKeyUser1 = UUID.randomUUID() + ".png";
        String validKeyCampaign = UUID.randomUUID() + ".png";
        String sharedKey = UUID.randomUUID() + ".png";

        // Asset personal for user1 (PENDING)
        jdbcTemplate.update("INSERT INTO media_assets (id, storage_key, owner_id, campaign_id, content_type, size_bytes, width, height, status) VALUES (?, ?, ?, NULL, 'image/png', 1024, 100, 100, 'PENDING')",
                UUID.randomUUID(), validKeyUser1, user1Id);

        // Asset scoped to campaign (PENDING)
        jdbcTemplate.update("INSERT INTO media_assets (id, storage_key, owner_id, campaign_id, content_type, size_bytes, width, height, status) VALUES (?, ?, ?, ?, 'image/png', 1024, 100, 100, 'PENDING')",
                UUID.randomUUID(), validKeyCampaign, user1Id, campaignId);

        // Asset scoped to campaign for shared key test (PENDING)
        jdbcTemplate.update("INSERT INTO media_assets (id, storage_key, owner_id, campaign_id, content_type, size_bytes, width, height, status) VALUES (?, ?, ?, ?, 'image/png', 1024, 100, 100, 'PENDING')",
                UUID.randomUUID(), sharedKey, user1Id, campaignId);

        // 4. Seed characters with JSONBs containing portraitUrl and various portrait_url values
        UUID charValidId = UUID.randomUUID();
        UUID charDataUrlId = UUID.randomUUID();
        UUID charExternalId = UUID.randomUUID();
        UUID charWrongUserId = UUID.randomUUID();

        // charValid: full URL from local storage with personal key of user1
        jdbcTemplate.update("INSERT INTO characters (id, user_id, campaign_id, name, sheet, proposed_sheet, sheet_last_level, portrait_url) " +
                        "VALUES (?, ?, ?, ?, " +
                        "'{\"name\":\"A\",\"portraitUrl\":\"data:image/png;base64,abc\"}'::jsonb, " +
                        "'{\"name\":\"A\",\"portraitUrl\":\"data:image/png;base64,abc\"}'::jsonb, " +
                        "'{\"name\":\"A\",\"portraitUrl\":\"data:image/png;base64,abc\"}'::jsonb, " +
                        "?)",
                charValidId, user1Id, campaignId, "Test Char " + runId + " Valid",
                "http://localhost:9000/chronicles/" + validKeyUser1 + "?v=1");

        // ticket for charValid with changes containing portraitUrl
        UUID ticketId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO character_review_tickets (id, character_id, player_id, campaign_id, changes, status) VALUES (?, ?, ?, ?, '{\"name\":\"A\",\"portraitUrl\":\"abc\"}'::jsonb, 'PENDING')",
                ticketId, charValidId, user1Id, campaignId);

        // charDataUrl: data:image/png
        jdbcTemplate.update("INSERT INTO characters (id, user_id, campaign_id, name, sheet, portrait_url) VALUES (?, ?, ?, ?, '{}'::jsonb, ?)",
                charDataUrlId, user1Id, campaignId, "Test Char " + runId + " DataUrl", "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");

        // charExternal: external URL
        jdbcTemplate.update("INSERT INTO characters (id, user_id, campaign_id, name, sheet, portrait_url) VALUES (?, ?, ?, ?, '{}'::jsonb, ?)",
                charExternalId, user1Id, campaignId, "Test Char " + runId + " External", "https://external.com/image.png");

        // charWrongUser: personal key of user1 on user2's character
        jdbcTemplate.update("INSERT INTO characters (id, user_id, campaign_id, name, sheet, portrait_url) VALUES (?, ?, ?, ?, '{}'::jsonb, ?)",
                charWrongUserId, user2Id, campaignId, "Test Char " + runId + " WrongUser", validKeyUser1);

        // 5. Seed NPC with wrong campaign key
        UUID npcWrongCampaignId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO campaign_npcs (id, campaign_id, name, portrait_url) VALUES (?, ?, ?, ?)",
                npcWrongCampaignId, otherCampaignId, "Test NPC " + runId + " WrongCamp", validKeyCampaign);

        // 6. Seed NPC and Lore sharing sharedKey (NPC higher priority than Lore)
        UUID npcSharedId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO campaign_npcs (id, campaign_id, name, portrait_url) VALUES (?, ?, ?, ?)",
                npcSharedId, campaignId, "Test NPC " + runId + " Shared", sharedKey);

        UUID loreSharedId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO campaign_lore (id, campaign_id, title, category, image_url) VALUES (?, ?, ?, 'CONTO', ?)",
                loreSharedId, campaignId, "Test Lore " + runId + " Shared", sharedKey);

        // 7. Seed Persona Lore with data.npcId and an image_url (D-11: image_url becomes NULL)
        UUID lorePersonaId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO campaign_lore (id, campaign_id, title, category, data, image_url) VALUES (?, ?, ?, 'persona', '{\"npcId\":\"some-npc-id\"}'::jsonb, ?)",
                lorePersonaId, campaignId, "Test Lore " + runId + " Persona", validKeyCampaign);

        // 8. Run V13 migration script twice to verify idempotence
        runMigrationScript();
        runMigrationScript();

        // 9. Assertions

        // (a) JSONBs stripped
        String sheet = jdbcTemplate.queryForObject("SELECT sheet::text FROM characters WHERE id = ?", String.class, charValidId);
        String proposedSheet = jdbcTemplate.queryForObject("SELECT proposed_sheet::text FROM characters WHERE id = ?", String.class, charValidId);
        String sheetLastLevel = jdbcTemplate.queryForObject("SELECT sheet_last_level::text FROM characters WHERE id = ?", String.class, charValidId);
        String ticketChanges = jdbcTemplate.queryForObject("SELECT changes::text FROM character_review_tickets WHERE id = ?", String.class, ticketId);

        assertThat(sheet).doesNotContain("portraitUrl");
        assertThat(proposedSheet).doesNotContain("portraitUrl");
        assertThat(sheetLastLevel).doesNotContain("portraitUrl");
        assertThat(ticketChanges).doesNotContain("portraitUrl");

        // (b) Characters portrait_url normalizations
        String charValidPort = jdbcTemplate.queryForObject("SELECT portrait_url FROM characters WHERE id = ?", String.class, charValidId);
        String charDataPort = jdbcTemplate.queryForObject("SELECT portrait_url FROM characters WHERE id = ?", String.class, charDataUrlId);
        String charExtPort = jdbcTemplate.queryForObject("SELECT portrait_url FROM characters WHERE id = ?", String.class, charExternalId);
        String charWrongUserPort = jdbcTemplate.queryForObject("SELECT portrait_url FROM characters WHERE id = ?", String.class, charWrongUserId);

        assertThat(charValidPort).isEqualTo(validKeyUser1);
        assertThat(charDataPort).isNull();
        assertThat(charExtPort).isNull();
        assertThat(charWrongUserPort).isNull();

        // (c) NPC with wrong campaign key -> null
        String npcWrongCampPort = jdbcTemplate.queryForObject("SELECT portrait_url FROM campaign_npcs WHERE id = ?", String.class, npcWrongCampaignId);
        assertThat(npcWrongCampPort).isNull();

        // (d) Shared key: NPC keeps it, Lore becomes null
        String npcSharedPort = jdbcTemplate.queryForObject("SELECT portrait_url FROM campaign_npcs WHERE id = ?", String.class, npcSharedId);
        String loreSharedPort = jdbcTemplate.queryForObject("SELECT image_url FROM campaign_lore WHERE id = ?", String.class, loreSharedId);
        assertThat(npcSharedPort).isEqualTo(sharedKey);
        assertThat(loreSharedPort).isNull();

        // (e) Persona lore with data.npcId -> null
        String lorePersonaPort = jdbcTemplate.queryForObject("SELECT image_url FROM campaign_lore WHERE id = ?", String.class, lorePersonaId);
        assertThat(lorePersonaPort).isNull();

        // (f) Referenced assets are now CONFIRMED
        String validKeyUser1Status = jdbcTemplate.queryForObject("SELECT status FROM media_assets WHERE storage_key = ?", String.class, validKeyUser1);
        String sharedKeyStatus = jdbcTemplate.queryForObject("SELECT status FROM media_assets WHERE storage_key = ?", String.class, sharedKey);
        assertThat(validKeyUser1Status).isEqualTo("CONFIRMED");
        assertThat(sharedKeyStatus).isEqualTo("CONFIRMED");

        // (g) bestiary_monsters.portrait_url column does not exist
        List<String> columns = jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_name = 'bestiary_monsters' AND column_name = 'portrait_url'",
                String.class
        );
        assertThat(columns).isEmpty();
    }

    private void runMigrationScript() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V13__image_keys_cleanup_and_bestiary_portrait_drop.sql"));
        }
    }
}
