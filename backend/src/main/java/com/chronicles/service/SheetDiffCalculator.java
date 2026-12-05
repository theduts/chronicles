package com.chronicles.service;

import com.chronicles.domain.jsonb.CharacterSheet;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Calcula o delta estruturado entre duas fichas no formato {@code {campo: {last, new}}}.
 * Objetos são comparados recursivamente; listas de objetos com chave única ({@code name}, {@code group} ou {@code id})
 * são comparadas item a item (ex.: perícias e magias); demais listas são comparadas por inteiro.
 */
@Component
@RequiredArgsConstructor
public class SheetDiffCalculator {

    private final ObjectMapper objectMapper;

    public ObjectNode diff(CharacterSheet last, CharacterSheet proposed) {
        JsonNode lastNode = stripFreeEditFields(last == null ? objectMapper.createObjectNode() : objectMapper.valueToTree(last));
        JsonNode newNode = stripFreeEditFields(proposed == null ? objectMapper.createObjectNode() : objectMapper.valueToTree(proposed));
        return diffObjects(lastNode, newNode);
    }

    /**
     * Remove campos de edição livre em sessão (dano/gasto de atributos vitais, tesouro,
     * itens livres da mochila e estado {@code isEquipped} de armaduras) para que alterações
     * neles nunca entrem em tickets de revisão do Mestre.
     */
    private JsonNode stripFreeEditFields(JsonNode root) {
        if (!(root instanceof ObjectNode obj)) {
            return root;
        }
        obj.remove("treasure");
        obj.remove("descricaoEfeitos");
        JsonNode spNode = obj.get("statusPoints");
        if (spNode instanceof ObjectNode sp) {
            removeField(sp, "vida", "danoSofrido");
            removeField(sp, "psi", "esforcoMental");
            removeField(sp, "psi", "estadoMental");
            removeField(sp, "heroicos", "danoSofrido");
            removeField(sp, "magia", "magiaExaurida");
            removeField(sp, "fe", "feExaurida");
        }
        stripBackpackItems(obj);
        stripArmorEquippedFlag(obj);
        stripBlankStrings(obj, "aprimoramentosPositivos");
        stripBlankStrings(obj, "aprimoramentosNegativos");
        return obj;
    }

    /** Mantém em {@code items} apenas armas/armaduras ativas; itens livres da mochila não entram no diff de revisão. */
    private void stripBackpackItems(ObjectNode parent) {
        JsonNode node = parent.get("items");
        if (!(node instanceof ArrayNode array)) {
            return;
        }
        ArrayNode activeOnly = objectMapper.createArrayNode();
        for (JsonNode el : array) {
            if (isActiveEquipmentJsonNode(el)) {
                activeOnly.add(el);
            }
        }
        if (activeOnly.isEmpty()) {
            parent.remove("items");
        } else {
            parent.set("items", activeOnly);
        }
    }

    private boolean isActiveEquipmentJsonNode(JsonNode el) {
        if (el == null || !el.isObject()) {
            return false;
        }
        if (el.path("forcarEmItens").asBoolean(false)) {
            return false;
        }
        String categoria = el.path("categoria").asText("").trim().toLowerCase();
        return categoria.equals("armas")
                || categoria.equals("arma")
                || categoria.equals("armadura")
                || categoria.equals("escudo");
    }

    /** Remove {@code isEquipped} das armaduras para que vestir/desvestir em sessão não gere diff de revisão. */
    private void stripArmorEquippedFlag(ObjectNode parent) {
        JsonNode node = parent.get("armors");
        if (!(node instanceof ArrayNode array)) {
            return;
        }
        for (JsonNode el : array) {
            if (el instanceof ObjectNode armorObj) {
                armorObj.remove("isEquipped");
            }
        }
    }

    private void stripBlankStrings(ObjectNode parent, String fieldName) {
        JsonNode node = parent.get(fieldName);
        if (!(node instanceof ArrayNode array)) {
            return;
        }
        ArrayNode cleaned = objectMapper.createArrayNode();
        for (JsonNode el : array) {
            if (el != null && el.isTextual() && !el.asText().trim().isEmpty()) {
                cleaned.add(el);
            }
        }
        parent.set(fieldName, cleaned);
    }

    private void removeField(ObjectNode statusPoints, String statKey, String fieldName) {
        JsonNode statNode = statusPoints.get(statKey);
        if (statNode instanceof ObjectNode statObj) {
            statObj.remove(fieldName);
        }
    }

    private ObjectNode diffObjects(JsonNode last, JsonNode proposed) {
        ObjectNode result = objectMapper.createObjectNode();
        Set<String> keys = new LinkedHashSet<>();
        last.fieldNames().forEachRemaining(keys::add);
        proposed.fieldNames().forEachRemaining(keys::add);

        for (String key : keys) {
            JsonNode d = diffValues(last.get(key), proposed.get(key));
            if (d != null) {
                result.set(key, d);
            }
        }
        return result;
    }

    /** Retorna null quando não há diferença. */
    private JsonNode diffValues(JsonNode l, JsonNode n) {
        boolean lMissing = l == null || l.isNull();
        boolean nMissing = n == null || n.isNull();
        if (lMissing && nMissing) return null;
        // Flag booleana ausente equivale a false (ex.: hasAcuideArma gravado como false nas demais armas).
        if ((lMissing && isFalse(n)) || (nMissing && isFalse(l))) return null;
        if (!lMissing && !nMissing && l.equals(n)) return null;

        if (!lMissing && !nMissing && l.isObject() && n.isObject()) {
            ObjectNode nested = diffObjects(l, n);
            return nested.isEmpty() ? null : nested;
        }
        if (isKeyedList(l) && isKeyedList(n)) {
            ObjectNode nested = diffNamedLists(l, n);
            return nested.isEmpty() ? null : nested;
        }
        ObjectNode leaf = objectMapper.createObjectNode();
        leaf.set("last", lMissing ? objectMapper.nullNode() : l);
        leaf.set("new", nMissing ? objectMapper.nullNode() : n);
        return leaf;
    }

    private ObjectNode diffNamedLists(JsonNode last, JsonNode proposed) {
        Map<String, JsonNode> lastByName = byName(last);
        Map<String, JsonNode> newByName = byName(proposed);
        Set<String> names = new LinkedHashSet<>(lastByName.keySet());
        names.addAll(newByName.keySet());

        ObjectNode result = objectMapper.createObjectNode();
        for (String name : names) {
            JsonNode lastEl = lastByName.get(name);
            JsonNode newEl = newByName.get(name);
            JsonNode d = diffValues(lastEl, newEl);
            if (d != null) {
                result.set(uniqueLabel(result, displayName(newEl != null ? newEl : lastEl, name)), d);
            }
        }
        return result;
    }

    /**
     * Tickets gravados antes de os itens serem rotulados pelo nome guardam o {@code id} técnico como chave
     * em {@code items}/{@code armors}. Renomeia essas chaves usando os itens das fichas informadas;
     * ids que não aparecem em nenhuma ficha (ex.: item já excluído) são mantidos.
     */
    public JsonNode relabelLegacyItemKeys(JsonNode changes, CharacterSheet... sources) {
        if (!(changes instanceof ObjectNode obj)) return changes;
        Map<String, String> namesById = new java.util.HashMap<>();
        for (CharacterSheet sheet : sources) {
            if (sheet == null) continue;
            JsonNode tree = objectMapper.valueToTree(sheet);
            for (String list : new String[]{"items", "armors"}) {
                tree.path(list).forEach(el -> {
                    String id = el.path("id").asText("");
                    String name = displayName(el, "");
                    if (!id.isEmpty() && !name.isEmpty()) namesById.putIfAbsent(id, name);
                });
            }
        }
        if (namesById.isEmpty()) return changes;

        ObjectNode copy = obj.deepCopy();
        for (String list : new String[]{"items", "armors"}) {
            if (!(copy.get(list) instanceof ObjectNode entries)) continue;
            ObjectNode renamed = objectMapper.createObjectNode();
            entries.fields().forEachRemaining(e -> {
                String label = namesById.getOrDefault(e.getKey(), e.getKey());
                renamed.set(uniqueLabel(renamed, label), e.getValue());
            });
            copy.set(list, renamed);
        }
        return copy;
    }

    private static boolean isFalse(JsonNode node) {
        return node != null && node.isBoolean() && !node.asBoolean();
    }

    /**
     * Rótulo exibido no ticket: itens/armaduras pareados por {@code id} aparecem pelo nome
     * ({@code item} ou {@code nome}) em vez do identificador técnico.
     */
    private static String displayName(JsonNode el, String fallback) {
        if (el != null && el.isObject()) {
            for (String field : new String[]{"item", "nome"}) {
                String value = el.path(field).asText("").trim();
                if (!value.isEmpty() && el.path("name").isMissingNode() && el.path("group").isMissingNode()) {
                    return value;
                }
            }
        }
        return fallback;
    }

    /** Desambigua itens homônimos (ex.: duas "Adaga") com sufixo "#2", "#3"... */
    private static String uniqueLabel(ObjectNode result, String label) {
        if (!result.has(label)) return label;
        int n = 2;
        while (result.has(label + " #" + n)) n++;
        return label + " #" + n;
    }

    /** Lista vazia/ausente ou lista de objetos com chave única (aceita ausente como lista vazia). */
    private boolean isKeyedList(JsonNode node) {
        if (node == null || node.isNull()) return true;
        if (!(node instanceof ArrayNode array)) return false;
        Set<String> seen = new HashSet<>();
        for (JsonNode el : array) {
            String key = keyOf(el);
            if (key == null || !seen.add(key)) return false;
        }
        return true;
    }

    private Map<String, JsonNode> byName(JsonNode array) {
        Map<String, JsonNode> map = new LinkedHashMap<>();
        if (array != null) {
            array.forEach(el -> map.put(keyOf(el), el));
        }
        return map;
    }

    /** Identificador de um item de lista: "name" (magias), "group" + subgrupo escolhido (perícias) ou "id". */
    private String keyOf(JsonNode el) {
        if (!el.isObject()) return null;
        if (el.path("name").isTextual()) return el.get("name").asText();
        if (el.path("group").isTextual()) {
            String group = el.get("group").asText();
            String sub = el.path("chosenSubgroup").asText("");
            return sub.isBlank() ? group : group + " (" + sub + ")";
        }
        if (el.path("id").isTextual()) return el.get("id").asText();
        return null;
    }
}
