package com.chronicles.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MagicRulesValidatorTest {

    private static Map<String, Object> alloc(int criar, List<Map<String, Object>> caminhos) {
        Map<String, Object> m = new HashMap<>();
        m.put("criar", criar);
        m.put("controlar", 0);
        m.put("entender", 0);
        m.put("caminhos", caminhos);
        if (!caminhos.isEmpty()) {
            m.put("caminhoNome", caminhos.get(0).get("nome"));
            m.put("caminhoValor", caminhos.get(0).get("valor"));
        }
        return m;
    }

    private static Map<String, Object> caminho(String nome, Object valor) {
        Map<String, Object> m = new HashMap<>();
        m.put("nome", nome);
        m.put("valor", valor);
        return m;
    }

    private static Map<String, Object> spell(String forma, Object criar, Map<String, Object> caminhos) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", "Bola de Fogo");
        if (forma != null) m.put("forma", forma);
        m.put("criar", criar);
        m.put("caminhosValores", caminhos);
        return m;
    }

    private static void assertRejected(Map<String, Object> alloc, List<Map<String, Object>> spells, String fragment) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> MagicRulesValidator.validate(alloc, spells));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertTrue(ex.getReason() != null && ex.getReason().contains(fragment),
                () -> "mensagem \"" + ex.getReason() + "\" não contém \"" + fragment + "\"");
    }

    @Test
    void acceptsValidAllocationAndSpells() {
        assertDoesNotThrow(() -> MagicRulesValidator.validate(
                alloc(2, List.of(caminho("Fogo", 3), caminho("Extra-planar", 4), caminho("Água", 1))),
                List.of(spell("criar", 2, Map.of("Fogo", 3)), spell("entender", 0, Map.of("Meta-magia", 1)))
        ));
    }

    @Test
    void acceptsNullAndEmptyInputs() {
        assertDoesNotThrow(() -> MagicRulesValidator.validate(null, null));
        assertDoesNotThrow(() -> MagicRulesValidator.validate(new HashMap<>(), List.of()));
        assertDoesNotThrow(() -> MagicRulesValidator.validate((com.chronicles.dto.character.CharacterRequest) null));
    }

    @Test
    void acceptsNumericStringsAndDoubles() {
        assertDoesNotThrow(() -> MagicRulesValidator.validate(
                alloc(10, List.of(caminho("Luz", "4"), caminho("Trevas", 2.0))), null));
    }

    @Test
    void rejectsUnknownPathInAllocation() {
        assertRejected(alloc(1, List.of(caminho("Metais", 1))), null, "Caminho desconhecido");
        assertRejected(alloc(1, List.of(caminho("Arcano", 1))), null, "Caminho desconhecido");
    }

    @Test
    void rejectsUnknownPathInSpell() {
        assertRejected(null, List.of(spell("criar", 1, Map.of("Morte", 1))), "Caminho desconhecido");
    }

    @Test
    void rejectsPathAboveFour() {
        assertRejected(alloc(1, List.of(caminho("Fogo", 5))), null, "máximo de 4");
        assertRejected(null, List.of(spell("criar", 1, Map.of("Fogo", 5))), "máximo de 4");
    }

    @Test
    void rejectsFormAboveTen() {
        assertRejected(alloc(11, List.of(caminho("Fogo", 1))), null, "máximo de 10");
        assertRejected(null, List.of(spell("criar", 11, Map.of("Fogo", 1))), "máximo de 10");
    }

    @Test
    void rejectsNegativeValues() {
        assertRejected(alloc(-1, List.of(caminho("Fogo", 1))), null, "negativo");
        assertRejected(alloc(1, List.of(caminho("Fogo", -2))), null, "negativo");
        assertRejected(null, List.of(spell("criar", 1, Map.of("Fogo", -1))), "negativo");
    }

    @Test
    void rejectsInvalidFormaAndGarbageValues() {
        assertRejected(null, List.of(spell("destruir", 1, Map.of("Fogo", 1))), "Forma inválida");
        assertRejected(alloc(1, List.of(caminho("Fogo", "muito"))), null, "Valor inválido");
    }
}
