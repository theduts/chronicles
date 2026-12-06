package com.chronicles.dto.auth;

/**
 * Envio da nova senha com o token recebido por e-mail. Sem Bean Validation pelo mesmo motivo de
 * {@link ForgotPasswordRequest}: a validação acontece depois que o limite por IP contou a tentativa.
 */
public record ResetPasswordRequest(String token, String newPassword) {}
