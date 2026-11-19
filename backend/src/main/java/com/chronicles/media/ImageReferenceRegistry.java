package com.chronicles.media;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Registro único de todos os campos de imagem do sistema.
 * <p>
 * This is the single list of image fields; the persona linked to an NPC (D-11) has no own key
 * and is covered by the NPC column; the portrait that left the sheet JSON is covered by the character column.
 * <p>
 * Contém o mapeamento para as cinco colunas que armazenam chaves de mídia:
 * <ul>
 *   <li>characters.portrait_url</li>
 *   <li>campaign_npcs.portrait_url</li>
 *   <li>campaign_lore.image_url</li>
 *   <li>campaign_chronicles.illustration_url</li>
 *   <li>campaigns.illustration_url</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class ImageReferenceRegistry {

    private final JdbcTemplate jdbcTemplate;

    private enum ImageColumn {
        CHARACTER_PORTRAIT(
                "characters",
                "portrait_url",
                "character",
                "SELECT id, campaign_id, user_id FROM characters WHERE portrait_url = ? FOR UPDATE",
                "UPDATE characters SET portrait_url = NULL WHERE id = ? AND portrait_url = ?"
        ),
        NPC_PORTRAIT(
                "campaign_npcs",
                "portrait_url",
                "npc",
                "SELECT id, campaign_id, NULL FROM campaign_npcs WHERE portrait_url = ? FOR UPDATE",
                "UPDATE campaign_npcs SET portrait_url = NULL WHERE id = ? AND portrait_url = ?"
        ),
        LORE_IMAGE(
                "campaign_lore",
                "image_url",
                "lore",
                "SELECT id, campaign_id, NULL FROM campaign_lore WHERE image_url = ? FOR UPDATE",
                "UPDATE campaign_lore SET image_url = NULL WHERE id = ? AND image_url = ?"
        ),
        CHRONICLE_ILLUSTRATION(
                "campaign_chronicles",
                "illustration_url",
                "chronicle",
                "SELECT id, campaign_id, NULL FROM campaign_chronicles WHERE illustration_url = ? FOR UPDATE",
                "UPDATE campaign_chronicles SET illustration_url = NULL WHERE id = ? AND illustration_url = ?"
        ),
        CAMPAIGN_ILLUSTRATION(
                "campaigns",
                "illustration_url",
                "campaign",
                "SELECT id, id AS campaign_id, dm_id AS owner_id FROM campaigns WHERE illustration_url = ? FOR UPDATE",
                "UPDATE campaigns SET illustration_url = NULL WHERE id = ? AND illustration_url = ?"
        );

        final String tableName;
        final String columnName;
        final String entityName;
        final String lockQuery;
        final String clearUpdate;

        ImageColumn(String tableName, String columnName, String entityName, String lockQuery, String clearUpdate) {
            this.tableName = tableName;
            this.columnName = columnName;
            this.entityName = entityName;
            this.lockQuery = lockQuery;
            this.clearUpdate = clearUpdate;
        }
    }

    private static final String IS_REFERENCED_SQL =
            "SELECT EXISTS (SELECT 1 FROM characters WHERE portrait_url = ?) " +
            "   OR EXISTS (SELECT 1 FROM campaign_npcs WHERE portrait_url = ?) " +
            "   OR EXISTS (SELECT 1 FROM campaign_lore WHERE image_url = ?) " +
            "   OR EXISTS (SELECT 1 FROM campaign_chronicles WHERE illustration_url = ?) " +
            "   OR EXISTS (SELECT 1 FROM campaigns WHERE illustration_url = ?)";

    /**
     * Verifica se a chave de mídia está presente em qualquer uma das cinco colunas.
     * Retorna false imediatamente se a chave for nula ou em branco.
     * Propaga exceções de banco (DataAccessException) sem capturá-las (D-14).
     */
    public boolean isReferenced(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        Boolean result = jdbcTemplate.queryForObject(
                IS_REFERENCED_SQL,
                Boolean.class,
                key, key, key, key, key
        );
        return Boolean.TRUE.equals(result);
    }

    /**
     * Trava as linhas de entidades que utilizam a chave especificada (SELECT ... FOR UPDATE).
     */
    public List<ImageReference> lockReferences(String key) {
        if (key == null || key.isBlank()) {
            return List.of();
        }
        List<ImageReference> references = new ArrayList<>();
        for (ImageColumn col : ImageColumn.values()) {
            List<ImageReference> found = jdbcTemplate.query(
                    col.lockQuery,
                    (rs, rowNum) -> new ImageReference(
                            col.entityName,
                            rs.getObject(1, UUID.class),
                            rs.getObject(2, UUID.class),
                            rs.getObject(3, UUID.class)
                    ),
                    key
            );
            references.addAll(found);
        }
        return references;
    }

    /**
     * Limpa a referência da entidade (coluna = NULL) onde id = ? AND column = ?.
     */
    public int clear(ImageReference reference, String key) {
        if (reference == null || key == null || key.isBlank()) {
            return 0;
        }
        for (ImageColumn col : ImageColumn.values()) {
            if (col.entityName.equals(reference.entity())) {
                return jdbcTemplate.update(col.clearUpdate, reference.entityId(), key);
            }
        }
        return 0;
    }
}
