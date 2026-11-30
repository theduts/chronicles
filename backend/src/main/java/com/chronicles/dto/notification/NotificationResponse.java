package com.chronicles.dto.notification;

import com.chronicles.domain.NotificationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Payload de resposta de notificação. Nunca contém e-mails de usuários.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NotificationResponse {
    private UUID id;
    private NotificationType type;
    private boolean read;
    private boolean actionable;
    private Instant createdAt;
    private UUID campaignId;
    private String campaignName;
    private String actorName;
    private boolean actorIsAdmin;
    private String characterName;
    private UUID refId;
}
