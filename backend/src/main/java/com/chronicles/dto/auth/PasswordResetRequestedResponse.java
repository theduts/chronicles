package com.chronicles.dto.auth;

/** Resposta única do pedido de redefinição, igual exista a conta ou não. */
public record PasswordResetRequestedResponse(String message) {

    public static final String NEUTRAL_MESSAGE =
            "Se existir uma conta com esses dados, enviamos um link de redefinição para o e-mail cadastrado.";

    public static PasswordResetRequestedResponse neutral() {
        return new PasswordResetRequestedResponse(NEUTRAL_MESSAGE);
    }
}
