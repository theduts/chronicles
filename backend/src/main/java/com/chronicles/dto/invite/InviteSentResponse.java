package com.chronicles.dto.invite;

import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InviteSentResponse {

    public static final String UNIFORM_MESSAGE = "Convite enviado! Se o usuário existir, ele será notificado";

    private String message;

    public static InviteSentResponse uniform() {
        return new InviteSentResponse(UNIFORM_MESSAGE);
    }
}
