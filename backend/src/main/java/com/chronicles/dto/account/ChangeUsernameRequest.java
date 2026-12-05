package com.chronicles.dto.account;

import com.chronicles.validation.ValidUsername;
import jakarta.validation.constraints.NotBlank;

public record ChangeUsernameRequest(
        @NotBlank(message = "O nome de usuário é obrigatório")
        @ValidUsername
        String username
) {
    public ChangeUsernameRequest {
        if (username != null) {
            username = username.trim();
        }
    }
}
