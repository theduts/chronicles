package com.chronicles.dto.invite;

import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Convite visto pelo convidado: identifica o Mestre apenas pelo nome de exibição, nunca pelo e-mail. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReceivedInviteResponse {
    private UUID id;
    private UUID campaignId;
    private String campaignName;
    private String dmName;
    private Instant createdAt;
    private Instant expiresAt;
}
