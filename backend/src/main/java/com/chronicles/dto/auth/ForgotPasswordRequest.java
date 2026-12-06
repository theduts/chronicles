package com.chronicles.dto.auth;

/**
 * Pedido de redefinição de senha. Sem anotações de Bean Validation de propósito: elas rodariam antes do
 * controller e um pedido inválido escaparia do limite por IP (regra 39 do AGENTS.md). O serviço valida
 * depois de contar a tentativa.
 *
 * @param identifier e-mail ou nome de usuário, como no login
 */
public record ForgotPasswordRequest(String identifier) {}
