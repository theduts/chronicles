package com.chronicles.dto.campaign;

import jakarta.validation.constraints.Size;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AddPlayerRequest {
    /** Os códigos têm 8 (legados) ou 12 caracteres; o limite barra lixo antes de contar tentativa e consultar o banco. */
    @Size(max = 20, message = "Código de convite inválido")
    private String inviteCode;
}
