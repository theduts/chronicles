package com.chronicles.dto.account;

import jakarta.validation.constraints.NotBlank;

public record DeleteAccountRequest(
        @NotBlank(message = "Informe sua senha atual.")
        String password,
        @NotBlank(message = "Digite seu e-mail para confirmar a exclusão.")
        String confirmationEmail
) {
    public DeleteAccountRequest {
        if (confirmationEmail != null) {
            confirmationEmail = confirmationEmail.trim();
        }
    }
}
