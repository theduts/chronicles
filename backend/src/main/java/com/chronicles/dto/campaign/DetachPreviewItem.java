package com.chronicles.dto.campaign;

import lombok.*;

import java.util.UUID;

/**
 * Personagem que ficaria sem campanha ao sair, remover jogador ou excluir a campanha (D-26).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DetachPreviewItem {
    private UUID characterId;
    private String name;
    private UUID ownerId;
}
