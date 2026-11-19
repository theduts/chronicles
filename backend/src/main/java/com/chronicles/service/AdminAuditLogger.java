package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Trilha de auditoria para ações de ROLE_ADMIN em campanhas de terceiros (D-24, D-27, FR-INV-13)
 * e remoções de imagens por terceiros pelo Mestre e administradores (Fase 12 D-09).
 * Nunca recebe nem registra endereços de e-mail: apenas ids.
 */
@Slf4j
@Component
public class AdminAuditLogger {

    public void logIfForeignAdmin(String action, User actor, Campaign campaign, UUID targetUserId) {
        if (actor.getRole() != Role.ROLE_ADMIN) {
            return;
        }
        if (campaign.getDm() != null && actor.getId().equals(campaign.getDm().getId())) {
            return;
        }
        log.info("[ADMIN-AUDIT] action={} adminId={} campaignId={} targetUserId={}",
                action, actor.getId(), campaign.getId(),
                targetUserId != null ? targetUserId : "none");
    }

    public void logImageRemoval(String action, User actor, String entity, UUID entityId, UUID campaignId, UUID imageOwnerId, String key) {
        log.info("[MEDIA-AUDIT] action={} actorId={} actorRole={} entity={} entityId={} campaignId={} imageOwnerId={} key={}",
                action,
                actor != null ? actor.getId() : "none",
                actor != null ? actor.getRole() : "none",
                entity,
                entityId != null ? entityId : "none",
                campaignId != null ? campaignId : "none",
                imageOwnerId != null ? imageOwnerId : "none",
                key);
    }

    public void logImageRemovalIfForeignAdmin(String action, User actor, Campaign campaign, String entity, UUID entityId, String key) {
        if (actor == null || actor.getRole() != Role.ROLE_ADMIN) {
            return;
        }
        if (campaign != null && campaign.getDm() != null && actor.getId().equals(campaign.getDm().getId())) {
            return;
        }
        UUID campaignId = campaign != null ? campaign.getId() : null;
        UUID imageOwnerId = (campaign != null && campaign.getDm() != null) ? campaign.getDm().getId() : null;
        logImageRemoval(action, actor, entity, entityId, campaignId, imageOwnerId, key);
    }
}
