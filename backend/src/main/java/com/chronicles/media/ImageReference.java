package com.chronicles.media;

import java.util.UUID;

/**
 * Representa uma referência a uma imagem persistida em uma coluna de entidade.
 *
 * @param entity     nome descritivo da entidade ("character", "npc", "lore", "chronicle", "campaign")
 * @param entityId   identificador da entidade que usa a imagem
 * @param campaignId identificador da campanha da entidade (pode ser nulo para personagem fora de mesa)
 * @param ownerId    identificador do proprietário (user_id para personagem, dm_id para campanha, nulo para demais)
 */
public record ImageReference(
        String entity,
        UUID entityId,
        UUID campaignId,
        UUID ownerId
) {}
