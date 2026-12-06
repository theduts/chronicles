package com.chronicles.controller;

import com.chronicles.dto.auth.ForgotPasswordRequest;
import com.chronicles.dto.auth.PasswordResetRequestedResponse;
import com.chronicles.dto.auth.ResetPasswordRequest;
import com.chronicles.security.ClientIpResolver;
import com.chronicles.service.PasswordResetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Endpoints para registro e autenticação de usuários via JWT")
public class PasswordResetController {

    private final PasswordResetService passwordResetService;
    private final ClientIpResolver clientIpResolver;

    @PostMapping("/forgot-password")
    @Operation(
            summary = "Pedir redefinição de senha",
            description = "Envia um link de redefinição para o e-mail da conta, quando ela existe. A resposta é sempre "
                    + "a mesma (202), exista a conta ou não. Só o limite por IP responde 429.")
    public ResponseEntity<PasswordResetRequestedResponse> forgotPassword(
            @RequestBody ForgotPasswordRequest request, HttpServletRequest httpRequest) {
        passwordResetService.requestReset(request.identifier(), clientIpResolver.resolve(httpRequest));
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(PasswordResetRequestedResponse.neutral());
    }

    @PostMapping("/reset-password")
    @Operation(
            summary = "Redefinir a senha com o token do e-mail",
            description = "204 em sucesso (todas as sessões da conta são encerradas). 410 para link inválido, "
                    + "expirado, já usado ou substituído; 400 para senha fora da política ou igual à atual.")
    public ResponseEntity<Void> resetPassword(
            @RequestBody ResetPasswordRequest request, HttpServletRequest httpRequest) {
        passwordResetService.confirmReset(request.token(), request.newPassword(), clientIpResolver.resolve(httpRequest));
        return ResponseEntity.noContent().build();
    }
}
