package com.chronicles.dto.invite;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InviteRequest {

    @NotBlank(message = "Informe o e-mail do jogador")
    @Email(message = "E-mail inválido")
    private String email;

    /** Remove espaços ao redor antes da validação, para que " Fulano@Mail.com " seja aceito (FR-INV-03 encoding). */
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }
}
