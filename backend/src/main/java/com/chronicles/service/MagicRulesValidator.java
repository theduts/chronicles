package com.chronicles.service;

import com.chronicles.dto.character.CharacterRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Valida os limites de magia que não dependem da leitura dos aprimoramentos
 * (decisions/magia_fe_reestruturação.md, Fase 6): Caminhos oficiais, no máximo 4 por Caminho,
 * no máximo 10 por Forma e nenhum valor negativo, tanto na distribuição de Focus quanto nas magias.
 * Totais (PM, Fé, Focus disponível) não são recalculados aqui: o Mestre revisa a ficha.
 * Espelha {@code frontend/src/utils/magicRules.ts}.
 */
public final class MagicRulesValidator {

    /** Caminhos do Cap. 9 (L15, L31–42) mais Caos, regra da casa (§3.1). */
    public static final Set<String> MAGIC_PATHS = Set.of(
            "Fogo", "Água", "Ar", "Terra", "Luz", "Trevas", "Plantas", "Animais",
            "Humanos", "Mortos", "Extra-planar", "Meta-magia", "Caos"
    );
    public static final List<String> MAGIC_FORMS = List.of("criar", "controlar", "entender");
    public static final int PATH_MAX = 4;
    public static final int FORM_MAX = 10;

    private MagicRulesValidator() {
    }

    /** Valida a ficha enviada; lança 400 na primeira violação. Aceita {@code null}. */
    public static void validate(CharacterRequest request) {
        if (request == null) {
            return;
        }
        validate(request.getFocusAllocation(), request.getSpells());
    }

    public static void validate(Map<String, Object> focusAllocation, List<Map<String, Object>> spells) {
        if (focusAllocation != null) {
            validateFocusAllocation(focusAllocation);
        }
        if (spells != null) {
            for (Map<String, Object> spell : spells) {
                if (spell != null) {
                    validateSpell(spell);
                }
            }
        }
    }

    private static void validateFocusAllocation(Map<String, Object> alloc) {
        for (String form : MAGIC_FORMS) {
            checkRange(alloc.get(form), FORM_MAX, "Forma " + form + " na distribuição de Focus");
        }
        Object caminhoNome = alloc.get("caminhoNome");
        if (caminhoNome instanceof String nome && !nome.isBlank()) {
            checkPathName(nome, "distribuição de Focus");
        }
        checkRange(alloc.get("caminhoValor"), PATH_MAX, "Caminho principal na distribuição de Focus");

        Object caminhos = alloc.get("caminhos");
        if (caminhos == null) {
            return;
        }
        if (!(caminhos instanceof List<?> list)) {
            throw badRequest("Caminhos da distribuição de Focus em formato inválido.");
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> caminho)) {
                throw badRequest("Caminho da distribuição de Focus em formato inválido.");
            }
            Object nome = caminho.get("nome");
            if (!(nome instanceof String nomeStr)) {
                throw badRequest("Caminho da distribuição de Focus sem nome.");
            }
            checkPathName(nomeStr, "distribuição de Focus");
            checkRange(caminho.get("valor"), PATH_MAX, "Caminho " + nomeStr + " na distribuição de Focus");
        }
    }

    private static void validateSpell(Map<String, Object> spell) {
        String label = spell.get("name") instanceof String n && !n.isBlank() ? "magia \"" + n + "\"" : "magia";

        for (String form : MAGIC_FORMS) {
            checkRange(spell.get(form), FORM_MAX, "Forma " + form + " na " + label);
        }
        Object forma = spell.get("forma");
        if (forma != null && !(forma instanceof String f && MAGIC_FORMS.contains(f))) {
            throw badRequest("Forma inválida na " + label + ".");
        }

        Object caminhos = spell.get("caminhosValores");
        if (caminhos == null) {
            return;
        }
        if (!(caminhos instanceof Map<?, ?> map)) {
            throw badRequest("Caminhos da " + label + " em formato inválido.");
        }
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String nome = String.valueOf(entry.getKey());
            checkPathName(nome, label);
            checkRange(entry.getValue(), PATH_MAX, "Caminho " + nome + " na " + label);
        }
    }

    private static void checkPathName(String nome, String where) {
        String normalized = Normalizer.normalize(nome.trim(), Normalizer.Form.NFC);
        if (!MAGIC_PATHS.contains(normalized)) {
            throw badRequest("Caminho desconhecido na " + where + ": " + nome + ".");
        }
    }

    private static void checkRange(Object raw, int max, String what) {
        if (raw == null) {
            return;
        }
        double value;
        if (raw instanceof Number number) {
            value = number.doubleValue();
        } else if (raw instanceof String str) {
            if (str.isBlank()) {
                return;
            }
            try {
                value = Double.parseDouble(str.trim());
            } catch (NumberFormatException e) {
                throw badRequest("Valor inválido: " + what + ".");
            }
        } else {
            throw badRequest("Valor inválido: " + what + ".");
        }
        if (Double.isNaN(value) || value < 0) {
            throw badRequest(what + " não pode ser negativo.");
        }
        if (value > max) {
            throw badRequest(what + " passa do máximo de " + max + ".");
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
