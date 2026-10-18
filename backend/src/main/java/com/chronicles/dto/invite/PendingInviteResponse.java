package com.chronicles.dto.invite;

import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Convite pendente visto pelo Mestre/admin da campanha (FR-INV-04, D-28): inclui o e-mail do convidado. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PendingInviteResponse {
    private UUID id;
    private UUID inviteeUserId;
    private String inviteeName;
    private String inviteeEmail;
    private Instant createdAt;
    private Instant expiresAt;
}
