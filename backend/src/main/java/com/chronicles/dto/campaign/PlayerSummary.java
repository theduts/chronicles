package com.chronicles.dto.campaign;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;

import java.util.UUID;

/**
 * Jogador de uma campanha. O e-mail só é preenchido para o Mestre da campanha e para o admin
 * (FR-INV-11); para os demais a chave fica ausente do JSON.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PlayerSummary {
    private UUID userId;
    private String name;
    private String email;
}
