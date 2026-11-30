package com.chronicles.repository;

import com.chronicles.service.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class NotificationSchemaTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private FileStorageService fileStorageService;

    private final String runId = UUID.randomUUID().toString().substring(0, 8);

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM notifications WHERE recipient_user_id IN (SELECT id FROM users WHERE email LIKE ?)", "%" + runId + "@test.com");
        jdbcTemplate.update("DELETE FROM notifications WHERE actor_user_id IN (SELECT id FROM users WHERE email LIKE ?)", "%" + runId + "@test.com");
        jdbcTemplate.update("DELETE FROM campaigns WHERE name LIKE ?", "Test Camp " + runId + "%");
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE ?", "%" + runId + "@test.com");
    }

    private UUID createUser(String prefix) {
        UUID userId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO users (id, username, email, password_hash, role, is_active) VALUES (?, ?, ?, 'hash', 'ROLE_USER', true)",
                userId, prefix + "_" + runId, prefix + "_" + runId + "@test.com");
        return userId;
    }

    private UUID createCampaign(UUID dmId) {
        UUID campaignId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO campaigns (id, dm_id, name, invite_code) VALUES (?, ?, ?, ?)",
                campaignId, dmId, "Test Camp " + runId, "INV_" + runId);
        return campaignId;
    }

    @Test
    @DisplayName("chk_notifications_type rejeita tipo não cadastrado")
    void checkConstraintRejectsInvalidType() {
        UUID recipientId = createUser("recip_invalid");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO notifications (id, recipient_user_id, type, read, created_at) VALUES (?, ?, 'FOO', false, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), recipientId
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("chk_notifications_read_at rejeita read=true sem read_at ou read=false com read_at")
    void checkConstraintEnforcesReadAndReadAtConsistency() {
        UUID recipientId = createUser("recip_read_chk");

        // read = true com read_at NULL deve falhar
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO notifications (id, recipient_user_id, type, read, read_at, created_at) VALUES (?, ?, 'INVITE_RECEIVED', true, NULL, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), recipientId
        )).isInstanceOf(DataIntegrityViolationException.class);

        // read = false com read_at preenchido deve falhar
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO notifications (id, recipient_user_id, type, read, read_at, created_at) VALUES (?, ?, 'INVITE_RECEIVED', false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), recipientId
        )).isInstanceOf(DataIntegrityViolationException.class);

        // read = false com read_at NULL deve ter sucesso
        UUID notif1 = UUID.randomUUID();
        int inserted1 = jdbcTemplate.update(
                "INSERT INTO notifications (id, recipient_user_id, type, read, read_at, created_at) VALUES (?, ?, 'INVITE_RECEIVED', false, NULL, CURRENT_TIMESTAMP)",
                notif1, recipientId
        );
        assertThat(inserted1).isEqualTo(1);

        // read = true com read_at preenchido deve ter sucesso
        UUID notif2 = UUID.randomUUID();
        int inserted2 = jdbcTemplate.update(
                "INSERT INTO notifications (id, recipient_user_id, type, read, read_at, created_at) VALUES (?, ?, 'INVITE_RECEIVED', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                notif2, recipientId
        );
        assertThat(inserted2).isEqualTo(1);
    }

    @Test
    @DisplayName("pg_indexes contém todos os índices esperados na tabela notifications")
    void pgIndexesContainsExpectedIndexes() {
        List<String> indexNames = jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename = 'notifications'",
                String.class
        );

        assertThat(indexNames).contains(
                "idx_notifications_recipient_read",
                "idx_notifications_campaign",
                "idx_notifications_actor",
                "idx_notifications_created_at",
                "idx_notifications_read_at"
        );
    }

    @Test
    @DisplayName("Cascata: deletar campanha remove suas notificações")
    void cascadeDeleteCampaignRemovesNotifications() {
        UUID dmId = createUser("dm_casc_camp");
        UUID recipientId = createUser("recip_casc_camp");
        UUID campaignId = createCampaign(dmId);

        UUID notifId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO notifications (id, recipient_user_id, type, campaign_id, read, created_at) VALUES (?, ?, 'PLAYER_JOINED', ?, false, CURRENT_TIMESTAMP)",
                notifId, recipientId, campaignId
        );

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notifications WHERE id = ?", Integer.class, notifId)).isEqualTo(1);

        jdbcTemplate.update("DELETE FROM campaigns WHERE id = ?", campaignId);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notifications WHERE id = ?", Integer.class, notifId)).isZero();
    }

    @Test
    @DisplayName("Cascata: deletar recipient remove suas notificações")
    void cascadeDeleteRecipientRemovesNotifications() {
        UUID dmId = createUser("dm_casc_recip");
        UUID recipientId = createUser("recip_casc_recip");

        UUID notifId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO notifications (id, recipient_user_id, type, actor_user_id, read, created_at) VALUES (?, ?, 'INVITE_RECEIVED', ?, false, CURRENT_TIMESTAMP)",
                notifId, recipientId, dmId
        );

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notifications WHERE id = ?", Integer.class, notifId)).isEqualTo(1);

        jdbcTemplate.update("DELETE FROM users WHERE id = ?", recipientId);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notifications WHERE id = ?", Integer.class, notifId)).isZero();
    }

    @Test
    @DisplayName("Cascata: deletar actor define actor_user_id como NULL")
    void cascadeDeleteActorSetsActorUserIdToNull() {
        UUID actorId = createUser("actor_casc_actor");
        UUID recipientId = createUser("recip_casc_actor");

        UUID notifId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO notifications (id, recipient_user_id, type, actor_user_id, read, created_at) VALUES (?, ?, 'INVITE_RECEIVED', ?, false, CURRENT_TIMESTAMP)",
                notifId, recipientId, actorId
        );

        assertThat(jdbcTemplate.queryForObject("SELECT actor_user_id FROM notifications WHERE id = ?", UUID.class, notifId)).isEqualTo(actorId);

        jdbcTemplate.update("DELETE FROM users WHERE id = ?", actorId);

        UUID remainingActorId = jdbcTemplate.queryForObject("SELECT actor_user_id FROM notifications WHERE id = ?", UUID.class, notifId);
        assertThat(remainingActorId).isNull();
    }
}
