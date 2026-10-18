package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Trilha de auditoria para ações de ROLE_ADMIN em campanhas de terceiros (D-24, D-27, FR-INV-13).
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
}
