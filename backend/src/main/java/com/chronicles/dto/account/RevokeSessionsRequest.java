package com.chronicles.dto.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RevokeSessionsRequest(
        @NotBlank(message = "A senha atual é obrigatória")
        @Size(max = 1024, message = "A senha atual excede o limite permitido")
        String currentPassword
) {}
