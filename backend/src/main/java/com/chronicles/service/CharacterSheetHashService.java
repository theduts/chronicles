package com.chronicles.service;

import com.chronicles.domain.Character;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;

/**
 * Calcula o hash SHA-256 canônico de uma ficha de personagem, combinando as colunas
 * relacionais ({@code name}, {@code race}, {@code classKit}, {@code level}, {@code xp})
 * com o conteúdo completo de {@code sheet}, com ordenação determinística de chaves e
 * normalização de strings em branco e coleções/objetos vazios para evitar falsos positivos.
 */
@Service
public class CharacterSheetHashService {

    private final ObjectMapper canonicalMapper;

    public CharacterSheetHashService(ObjectMapper objectMapper) {
        this.canonicalMapper = objectMapper.copy()
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    }

    public String computeHash(Character character) {
        if (character == null) {
            throw new IllegalArgumentException("Character não pode ser nulo");
        }
        return computeHash(
                character.getName(),
                character.getRace(),
                character.getClassKit(),
                character.getCurrentLevel(),
                character.getXp(),
                character.getSheet()
        );
    }

    public String computeHash(
            String name,
            String race,
            String classKit,
            Integer level,
            Integer xp,
            CharacterSheet sheet
    ) {
        ObjectNode raw = sheet == null
                ? canonicalMapper.createObjectNode()
                : canonicalMapper.valueToTree(sheet);

        // Colunas relacionais são a fonte da verdade para metadados de topo da ficha.
        putOrRemoveText(raw, "name", name);
        putOrRemoveText(raw, "race", race);
        putOrRemoveText(raw, "classKit", classKit);
        raw.put("level", level != null ? level : 1);
        raw.put("xp", xp != null ? xp : 0);

        JsonNode normalized = normalizeNode(raw);
        ObjectNode canonical = (normalized instanceof ObjectNode obj)
                ? obj
                : canonicalMapper.createObjectNode();

        try {
            String json = canonicalMapper.writeValueAsString(canonical);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(json.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Falha ao calcular hash SHA-256 canônico da ficha", e);
        }
    }

    private void putOrRemoveText(ObjectNode node, String field, String value) {
        if (value == null || value.isBlank()) {
            node.remove(field);
        } else {
            node.put(field, value.trim());
        }
    }

    private JsonNode normalizeNode(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isTextual()) {
            String trimmed = node.asText().trim();
            return trimmed.isEmpty() ? null : TextNode.valueOf(trimmed);
        }
        if (node.isFloatingPointNumber()) {
            double val = node.asDouble();
            if (Double.isFinite(val) && val == Math.rint(val) && val >= Long.MIN_VALUE && val <= Long.MAX_VALUE) {
                return LongNode.valueOf((long) val);
            }
            return node;
        }
        if (node instanceof ArrayNode array) {
            ArrayNode normalizedArray = canonicalMapper.createArrayNode();
            for (JsonNode element : array) {
                JsonNode normEl = normalizeNode(element);
                if (normEl != null) {
                    normalizedArray.add(normEl);
                }
            }
            return normalizedArray.isEmpty() ? null : normalizedArray;
        }
        if (node instanceof ObjectNode obj) {
            TreeMap<String, JsonNode> sorted = new TreeMap<>();
            Iterator<Map.Entry<String, JsonNode>> fields = obj.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                JsonNode normVal = normalizeNode(entry.getValue());
                if (normVal != null) {
                    sorted.put(entry.getKey(), normVal);
                }
            }
            if (sorted.isEmpty()) {
                return null;
            }
            ObjectNode sortedObj = canonicalMapper.createObjectNode();
            for (Map.Entry<String, JsonNode> entry : sorted.entrySet()) {
                sortedObj.set(entry.getKey(), entry.getValue());
            }
            return sortedObj;
        }
        return node;
    }
}
