package com.chronicles.dto.account;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangeEmailRequest(
        @NotBlank(message = "A senha atual é obrigatória")
        @Size(max = 1024, message = "A senha atual excede o limite permitido")
        String currentPassword,

        @NotBlank(message = "O novo e-mail é obrigatório")
        @Email(message = "Formato de e-mail inválido")
        @Size(max = 255, message = "O e-mail não pode exceder 255 caracteres")
        String newEmail
) {
    public ChangeEmailRequest {
        if (newEmail != null) {
            newEmail = newEmail.trim();
        }
    }
}
