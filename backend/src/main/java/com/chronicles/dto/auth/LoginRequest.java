package com.chronicles.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
    @NotBlank(message = "O e-mail ou nome de usuário é obrigatório")
    // Mesmo limite de users.email e login_attempts.identifier (VARCHAR(255)): acima disso a gravação da
    // tentativa falhava com 500 e a falha não era contada.
    @Size(max = 255, message = "O e-mail ou nome de usuário não pode exceder 255 caracteres")
    String email,

    @NotBlank(message = "A senha é obrigatória")
    // Só barra payload gigante. Não aplicar aqui a política de senha do cadastro, para não trancar contas antigas.
    @Size(max = 1024, message = "A senha não pode exceder 1024 caracteres")
    String password
) {}
