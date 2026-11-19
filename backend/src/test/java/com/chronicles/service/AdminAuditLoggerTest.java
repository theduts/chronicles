package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class AdminAuditLoggerTest {

    private static final Pattern AUDIT = Pattern.compile("\\[ADMIN-AUDIT\\]");

    private final AdminAuditLogger logger = new AdminAuditLogger();

    private final UUID adminId = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private final UUID dmId = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private final UUID campaignId = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private final UUID targetId = UUID.fromString("44444444-4444-4444-4444-444444444444");

    private User user(UUID id, Role role) {
        return User.builder().id(id).email("actor-" + id + "@example.com")
                .username("u" + id.toString().substring(0, 4)).role(role).build();
    }

    private Campaign campaignOf(User dm) {
        return Campaign.builder().id(campaignId).name("Arton").dm(dm).build();
    }

    private int count(String text) {
        Matcher m = AUDIT.matcher(text);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    @Test
    @DisplayName("admin em campanha alheia: exatamente uma linha [ADMIN-AUDIT] com ids")
    void foreignAdmin_logsOneLine(CapturedOutput output) {
        User admin = user(adminId, Role.ROLE_ADMIN);
        Campaign campaign = campaignOf(user(dmId, Role.ROLE_USER));

        logger.logIfForeignAdmin("INVITE", admin, campaign, targetId);

        assertThat(count(output.getAll())).isEqualTo(1);
        assertThat(output.getAll()).contains("[ADMIN-AUDIT] action=INVITE adminId=" + adminId
                + " campaignId=" + campaignId + " targetUserId=" + targetId);
    }

    @Test
    @DisplayName("alvo nulo é renderizado como none")
    void nullTarget_rendersNone(CapturedOutput output) {
        User admin = user(adminId, Role.ROLE_ADMIN);
        Campaign campaign = campaignOf(user(dmId, Role.ROLE_USER));

        logger.logIfForeignAdmin("REGENERATE_CODE", admin, campaign, null);

        assertThat(count(output.getAll())).isEqualTo(1);
        assertThat(output.getAll()).containsPattern("targetUserId=none\\s*$");
    }

    @Test
    @DisplayName("admin que é o Mestre da campanha não gera log")
    void adminWhoIsDm_noLog(CapturedOutput output) {
        User admin = user(adminId, Role.ROLE_ADMIN);
        Campaign campaign = campaignOf(admin);

        logger.logIfForeignAdmin("INVITE", admin, campaign, targetId);

        assertThat(count(output.getAll())).isZero();
    }

    @Test
    @DisplayName("usuário comum não gera log")
    void regularUser_noLog(CapturedOutput output) {
        User regular = user(adminId, Role.ROLE_USER);
        Campaign campaign = campaignOf(user(dmId, Role.ROLE_USER));

        logger.logIfForeignAdmin("INVITE", regular, campaign, targetId);

        assertThat(count(output.getAll())).isZero();
    }

    @Test
    @DisplayName("a saída nunca contém o e-mail do ator")
    void output_neverContainsEmail(CapturedOutput output) {
        User admin = user(adminId, Role.ROLE_ADMIN);
        Campaign campaign = campaignOf(user(dmId, Role.ROLE_USER));

        logger.logIfForeignAdmin("CANCEL_INVITE", admin, campaign, targetId);

        assertThat(output.getAll()).doesNotContain("@example.com");
    }

    @Test
    @DisplayName("logImageRemoval grava linha [MEDIA-AUDIT] com todos os campos e sem e-mail")
    void logImageRemoval_success(CapturedOutput output) {
        User dm = user(dmId, Role.ROLE_USER);
        UUID charId = UUID.randomUUID();
        String key = "a1b2c3d4-e5f6-7890-abcd-ef1234567890.png";

        logger.logImageRemoval("PORTRAIT_REMOVE_DM", dm, "character", charId, campaignId, targetId, key);

        assertThat(output.getAll()).contains("[MEDIA-AUDIT] action=PORTRAIT_REMOVE_DM actorId=" + dmId
                + " actorRole=ROLE_USER entity=character entityId=" + charId
                + " campaignId=" + campaignId + " imageOwnerId=" + targetId + " key=" + key);
        assertThat(output.getAll()).doesNotContain("@example.com");
        assertThat(output.getAll()).doesNotContain("@");
    }

    @Test
    @DisplayName("logImageRemoval com campos nulos renderiza 'none'")
    void logImageRemoval_nullIds_rendersNone(CapturedOutput output) {
        String key = "b2c3d4e5-f6a7-8901-bcde-f12345678901.jpg";

        logger.logImageRemoval("IMAGE_CLEANUP", null, "campaign_lore", null, null, null, key);

        assertThat(output.getAll()).contains("[MEDIA-AUDIT] action=IMAGE_CLEANUP actorId=none actorRole=none entity=campaign_lore entityId=none campaignId=none imageOwnerId=none key=" + key);
    }

    @Test
    @DisplayName("logImageRemovalIfForeignAdmin grava quando admin em campanha alheia")
    void logImageRemovalIfForeignAdmin_foreignAdmin_logs(CapturedOutput output) {
        User admin = user(adminId, Role.ROLE_ADMIN);
        User dm = user(dmId, Role.ROLE_USER);
        Campaign campaign = campaignOf(dm);
        UUID loreId = UUID.randomUUID();
        String key = "c3d4e5f6-a7b8-9012-cdef-123456789012.png";

        logger.logImageRemovalIfForeignAdmin("LORE_IMAGE_REMOVE_ADMIN", admin, campaign, "lore", loreId, key);

        assertThat(output.getAll()).contains("[MEDIA-AUDIT] action=LORE_IMAGE_REMOVE_ADMIN actorId=" + adminId
                + " actorRole=ROLE_ADMIN entity=lore entityId=" + loreId
                + " campaignId=" + campaignId + " imageOwnerId=" + dmId + " key=" + key);
        assertThat(output.getAll()).doesNotContain("@");
    }

    @Test
    @DisplayName("logImageRemovalIfForeignAdmin não grava quando ator é usuário comum ou Mestre da campanha")
    void logImageRemovalIfForeignAdmin_regularOrOwnDm_noLog(CapturedOutput output) {
        User regular = user(UUID.randomUUID(), Role.ROLE_USER);
        User adminDm = user(adminId, Role.ROLE_ADMIN);
        Campaign campaign = campaignOf(adminDm);
        UUID npcId = UUID.randomUUID();
        String key = "d4e5f6a7-b8c9-0123-defa-123456789012.png";

        logger.logImageRemovalIfForeignAdmin("NPC_IMAGE_REMOVE", regular, campaign, "npc", npcId, key);
        logger.logImageRemovalIfForeignAdmin("NPC_IMAGE_REMOVE", adminDm, campaign, "npc", npcId, key);

        assertThat(output.getAll()).doesNotContain("[MEDIA-AUDIT]");
    }
}
