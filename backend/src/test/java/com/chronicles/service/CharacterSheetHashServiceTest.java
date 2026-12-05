package com.chronicles.service;

import com.chronicles.domain.jsonb.AttributeRow;
import com.chronicles.domain.jsonb.CharacterAttributes;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.domain.jsonb.Treasure;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CharacterSheetHashServiceTest {

    private CharacterSheetHashService hashService;

    @BeforeEach
    void setUp() {
        hashService = new CharacterSheetHashService(new ObjectMapper());
    }

    private CharacterSheet baseSheet() {
        return CharacterSheet.builder()
                .attributes(CharacterAttributes.builder()
                        .con(AttributeRow.builder().natural(12).pontosGastos(2).build())
                        .forAttr(AttributeRow.builder().natural(14).pontosGastos(4).build())
                        .build())
                .treasure(Treasure.builder().ouro(10).prata(5).bronze(0).build())
                .items(List.of("Tocha", Map.of("nome", "Corda", "qtd", 1)))
                .aprimoramentosPositivos(List.of("Sentidos Aguçados"))
                .build();
    }

    @Test
    @DisplayName("Hash tem 64 hex chars e ignora ordem de chaves em mapas aninhados")
    void hashIgnoresKeyOrdering() {
        Map<String, Object> focusA = new LinkedHashMap<>();
        focusA.put("criar", 2);
        focusA.put("controlar", 1);
        focusA.put("entender", 3);

        Map<String, Object> focusB = new LinkedHashMap<>();
        focusB.put("entender", 3);
        focusB.put("criar", 2);
        focusB.put("controlar", 1);

        CharacterSheet sheetA = baseSheet();
        sheetA.setFocusAllocation(focusA);

        CharacterSheet sheetB = baseSheet();
        sheetB.setFocusAllocation(focusB);

        String hashA = hashService.computeHash("Kaelen", "Humano", "Guerreiro", 1, 0, sheetA);
        String hashB = hashService.computeHash("Kaelen", "Humano", "Guerreiro", 1, 0, sheetB);

        assertThat(hashA).matches("[0-9a-f]{64}");
        assertThat(hashA).isEqualTo(hashB);
    }

    @Test
    @DisplayName("Normaliza strings em branco e coleções/objetos vazios sem falso positivo")
    void hashNormalizesBlankStringsAndEmptyCollections() {
        CharacterSheet sheetA = baseSheet();
        sheetA.setBackground(null);
        sheetA.setAprimoramentosNegativos(null);
        sheetA.setSpells(null);

        CharacterSheet sheetB = baseSheet();
        sheetB.setBackground("   ");
        sheetB.setAprimoramentosNegativos(List.of("", "   "));
        sheetB.setSpells(List.of());
        sheetB.setFocusAllocation(Map.of());

        String hashA = hashService.computeHash("  Kaelen ", "Humano", "Guerreiro", 1, 0, sheetA);
        String hashB = hashService.computeHash("Kaelen", "Humano", "Guerreiro", 1, 0, sheetB);

        assertThat(hashA).isEqualTo(hashB);
    }

    @Test
    @DisplayName("Alterar colunas relacionais fora do JSONB (name, race, classKit, level, xp) altera o hash")
    void hashDetectsRelationalColumnChanges() {
        CharacterSheet sheet = baseSheet();
        String base = hashService.computeHash("Kaelen", "Humano", "Guerreiro", 1, 0, sheet);

        assertThat(hashService.computeHash("Kaelen II", "Humano", "Guerreiro", 1, 0, sheet)).isNotEqualTo(base);
        assertThat(hashService.computeHash("Kaelen", "Elfo", "Guerreiro", 1, 0, sheet)).isNotEqualTo(base);
        assertThat(hashService.computeHash("Kaelen", "Humano", "Mago", 1, 0, sheet)).isNotEqualTo(base);
        assertThat(hashService.computeHash("Kaelen", "Humano", "Guerreiro", 2, 0, sheet)).isNotEqualTo(base);
        assertThat(hashService.computeHash("Kaelen", "Humano", "Guerreiro", 1, 50, sheet)).isNotEqualTo(base);
    }

    @Test
    @DisplayName("Alterar campos dentro de sheet (attributes, items, treasure) altera o hash")
    void hashDetectsSheetContentChanges() {
        String base = hashService.computeHash("Kaelen", "Humano", "Guerreiro", 1, 0, baseSheet());

        CharacterSheet changedAttr = baseSheet();
        changedAttr.getAttributes().getForAttr().setNatural(15);
        assertThat(hashService.computeHash("Kaelen", "Humano", "Guerreiro", 1, 0, changedAttr)).isNotEqualTo(base);

        CharacterSheet changedItems = baseSheet();
        changedItems.setItems(List.of("Tocha", Map.of("nome", "Corda", "qtd", 1), "Espada Bastarda"));
        assertThat(hashService.computeHash("Kaelen", "Humano", "Guerreiro", 1, 0, changedItems)).isNotEqualTo(base);

        CharacterSheet changedTreasure = baseSheet();
        changedTreasure.setTreasure(Treasure.builder().ouro(999).prata(5).bronze(0).build());
        assertThat(hashService.computeHash("Kaelen", "Humano", "Guerreiro", 1, 0, changedTreasure)).isNotEqualTo(base);
    }
}
