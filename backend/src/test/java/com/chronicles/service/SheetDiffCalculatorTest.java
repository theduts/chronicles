package com.chronicles.service;

import com.chronicles.domain.jsonb.AttributeRow;
import com.chronicles.domain.jsonb.CharacterAttributes;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.domain.jsonb.SkillRow;
import com.chronicles.domain.jsonb.StatPoint;
import com.chronicles.domain.jsonb.StatusPoints;
import com.chronicles.domain.jsonb.Treasure;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SheetDiffCalculatorTest {

    private final SheetDiffCalculator calculator = new SheetDiffCalculator(new ObjectMapper());

    @Test
    void returnsEmptyDeltaForIdenticalSheets() {
        CharacterSheet sheet = CharacterSheet.builder().name("A").level(1).build();
        assertTrue(calculator.diff(sheet, sheet).isEmpty());
    }

    @Test
    void detectsNestedAttributeChange() {
        CharacterSheet last = CharacterSheet.builder().attributes(CharacterAttributes.builder()
                .forAttr(AttributeRow.builder().natural(12).build()).build()).build();
        CharacterSheet proposed = CharacterSheet.builder().attributes(CharacterAttributes.builder()
                .forAttr(AttributeRow.builder().natural(14).build()).build()).build();

        ObjectNode delta = calculator.diff(last, proposed);

        assertEquals(12, delta.at("/attributes/for/natural/last").asInt());
        assertEquals(14, delta.at("/attributes/for/natural/new").asInt());
        assertEquals(1, delta.size());
    }

    @Test
    void diffsSkillsByNameAndIgnoresUnchanged() {
        CharacterSheet last = CharacterSheet.builder().skills(List.of(
                SkillRow.builder().group("Armas Brancas").build(),
                SkillRow.builder().group("Furtividade").build())).build();
        CharacterSheet proposed = CharacterSheet.builder().skills(List.of(
                SkillRow.builder().group("Armas Brancas").atkGasto(5).build(),
                SkillRow.builder().group("Furtividade").build())).build();

        ObjectNode delta = calculator.diff(last, proposed);

        assertTrue(delta.at("/skills/Armas Brancas/atkGasto/last").isNull());
        assertEquals(5, delta.at("/skills/Armas Brancas/atkGasto/new").asInt());
        assertTrue(delta.at("/skills/Furtividade").isMissingNode());
    }

    @Test
    void treatsNullBaseSheetAsEmpty() {
        ObjectNode delta = calculator.diff(null, CharacterSheet.builder().level(2).build());
        assertEquals(2, delta.at("/level/new").asInt());
    }

    @Test
    void emptyBaseListAddsEachItemByKey() {
        CharacterSheet last = CharacterSheet.builder().skills(List.of()).build();
        CharacterSheet proposed = CharacterSheet.builder().skills(List.of(
                SkillRow.builder().group("Idiomas").chosenSubgroup("Anões").build(),
                SkillRow.builder().group("Furtividade").build())).build();

        ObjectNode delta = calculator.diff(last, proposed);

        assertTrue(delta.at("/skills/Idiomas (Anões)/last").isNull());
        assertEquals("Idiomas", delta.at("/skills/Idiomas (Anões)/new/group").asText());
        assertTrue(delta.at("/skills/Furtividade/last").isNull());
    }

    @Test
    void sameGroupWithDifferentSubgroupsAreDistinctItems() {
        CharacterSheet last = CharacterSheet.builder().skills(List.of(
                SkillRow.builder().group("Idiomas").chosenSubgroup("Anões").build())).build();
        CharacterSheet proposed = CharacterSheet.builder().skills(List.of(
                SkillRow.builder().group("Idiomas").chosenSubgroup("Anões").build(),
                SkillRow.builder().group("Idiomas").chosenSubgroup("Elfos").build())).build();

        ObjectNode delta = calculator.diff(last, proposed);

        assertEquals(1, delta.get("skills").size());
        assertTrue(delta.at("/skills/Idiomas (Elfos)/last").isNull());
    }

    @Test
    void ignoresFreeEditVitalsAndTreasureButKeepsVitalTotals() {
        CharacterSheet last = CharacterSheet.builder()
                .statusPoints(StatusPoints.builder()
                        .vida(StatPoint.builder().valorFinal(20).danoSofrido(0).build())
                        .psi(StatPoint.builder().valorFinal(100).esforcoMental(0).estadoMental("Saudável").build())
                        .heroicos(StatPoint.builder().valorFinal(3).danoSofrido(0).build())
                        .magia(StatPoint.builder().valorFinal(10).magiaExaurida(0).build())
                        .fe(StatPoint.builder().valorFinal(5).feExaurida(0).build())
                        .build())
                .treasure(Treasure.builder().ouro(5).prata(10).bronze(20).build())
                .descricaoEfeitos("Efeito antigo")
                .build();

        CharacterSheet proposed = CharacterSheet.builder()
                .statusPoints(StatusPoints.builder()
                        .vida(StatPoint.builder().valorFinal(25).danoSofrido(8).build())
                        .psi(StatPoint.builder().valorFinal(100).esforcoMental(30).estadoMental("Instável").build())
                        .heroicos(StatPoint.builder().valorFinal(3).danoSofrido(2).build())
                        .magia(StatPoint.builder().valorFinal(10).magiaExaurida(6).build())
                        .fe(StatPoint.builder().valorFinal(5).feExaurida(3).build())
                        .build())
                .treasure(Treasure.builder().ouro(99).prata(88).bronze(77).build())
                .descricaoEfeitos("Efeito novo")
                .build();

        ObjectNode delta = calculator.diff(last, proposed);

        assertTrue(delta.at("/treasure").isMissingNode());
        assertTrue(delta.at("/descricaoEfeitos").isMissingNode());
        assertTrue(delta.at("/statusPoints/vida/danoSofrido").isMissingNode());
        assertTrue(delta.at("/statusPoints/psi").isMissingNode());
        assertTrue(delta.at("/statusPoints/heroicos").isMissingNode());
        assertTrue(delta.at("/statusPoints/magia").isMissingNode());
        assertTrue(delta.at("/statusPoints/fe").isMissingNode());
        assertEquals(20, delta.at("/statusPoints/vida/valorFinal/last").asInt());
        assertEquals(25, delta.at("/statusPoints/vida/valorFinal/new").asInt());
    }

    @Test
    void ignoresBlankLegacyEnhancementSlotsInDiff() {
        CharacterSheet last = CharacterSheet.builder()
                .aprimoramentosPositivos(List.of("", "", "", "", ""))
                .aprimoramentosNegativos(List.of("", "  ", "", "", ""))
                .build();
        CharacterSheet proposed = CharacterSheet.builder()
                .aprimoramentosPositivos(List.of("Fama (Nível 1)"))
                .aprimoramentosNegativos(List.of())
                .build();

        ObjectNode delta = calculator.diff(last, proposed);

        assertTrue(delta.at("/aprimoramentosNegativos").isMissingNode());
        assertEquals(0, delta.at("/aprimoramentosPositivos/last").size());
        assertEquals(1, delta.at("/aprimoramentosPositivos/new").size());
        assertEquals("Fama (Nível 1)", delta.at("/aprimoramentosPositivos/new/0").asText());
    }

    @Test
    void ignoresBackpackItemsAndArmorEquipToggleButDetectsEquipmentTransfers() {
        java.util.Map<String, Object> activeSword = java.util.Map.of(
                "id", "wpn-1", "item", "Espada Curta", "categoria", "armas"
        );
        java.util.Map<String, Object> backpackDagger = java.util.Map.of(
                "id", "bp-1", "item", "Adaga", "categoria", "armas", "forcarEmItens", true
        );
        java.util.Map<String, Object> promotedDagger = java.util.Map.of(
                "id", "bp-1", "item", "Adaga", "categoria", "armas", "forcarEmItens", false
        );
        java.util.Map<String, Object> rope = java.util.Map.of(
                "id", "bp-2", "item", "Corda 10m", "categoria", "objetos_comuns"
        );
        java.util.Map<String, Object> armorUnequipped = java.util.Map.of(
                "id", "arm-1", "nome", "Cota de Malha", "slot", "torso", "ip", 4, "isEquipped", false
        );
        java.util.Map<String, Object> armorEquipped = java.util.Map.of(
                "id", "arm-1", "nome", "Cota de Malha", "slot", "torso", "ip", 4, "isEquipped", true
        );

        // Apenas itens na mochila e alternar isEquipped -> diff vazio
        CharacterSheet last = CharacterSheet.builder()
                .items(List.of(activeSword, backpackDagger))
                .armors(List.of(armorUnequipped))
                .build();
        CharacterSheet proposedFreeOnly = CharacterSheet.builder()
                .items(List.of(activeSword, backpackDagger, rope, "Tocha"))
                .armors(List.of(armorEquipped))
                .build();

        assertTrue(calculator.diff(last, proposedFreeOnly).isEmpty());

        // Transferir arma da mochila para o card Armas -> detectado no diff
        CharacterSheet proposedTransfer = CharacterSheet.builder()
                .items(List.of(activeSword, promotedDagger, rope))
                .armors(List.of(armorEquipped))
                .build();

        ObjectNode transferDelta = calculator.diff(last, proposedTransfer);
        assertFalse(transferDelta.at("/items").isMissingNode());
        assertTrue(transferDelta.at("/armors").isMissingNode());
    }

    @Test
    void relabelsLegacyItemIdKeysUsingCharacterSheets() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        var legacy = mapper.readTree("""
                {"items": {"item_1": {"hasAcuideArma": {"last": null, "new": true}},
                           "item_gone": {"hasAcuideArma": {"last": null, "new": true}}},
                 "level": {"last": 1, "new": 2}}
                """);
        CharacterSheet sheet = CharacterSheet.builder().items(List.of(
                java.util.Map.of("id", "item_1", "item", "Adaga", "categoria", "armas"))).build();

        var relabeled = calculator.relabelLegacyItemKeys(legacy, sheet, null);

        assertTrue(relabeled.at("/items/Adaga/hasAcuideArma/new").asBoolean());
        assertFalse(relabeled.at("/items/item_gone").isMissingNode());
        assertEquals(2, relabeled.at("/level/new").asInt());
        assertFalse(legacy.at("/items/item_1").isMissingNode(), "original não deve ser mutado");
    }

    @Test
    void labelsWeaponsByNameAndIgnoresAbsentToFalseFlags() {
        java.util.Map<String, Object> dagger = java.util.Map.of("id", "item_1", "item", "Adaga", "categoria", "armas");
        java.util.Map<String, Object> sword = java.util.Map.of("id", "item_2", "item", "Espada", "categoria", "armas");
        java.util.Map<String, Object> sword2 = java.util.Map.of("id", "item_3", "item", "Espada", "categoria", "armas");

        CharacterSheet last = CharacterSheet.builder().items(List.of(dagger, sword, sword2)).build();
        CharacterSheet proposed = CharacterSheet.builder().items(List.of(
                java.util.Map.of("id", "item_1", "item", "Adaga", "categoria", "armas", "hasAcuideArma", true),
                java.util.Map.of("id", "item_2", "item", "Espada", "categoria", "armas", "hasAcuideArma", false,
                        "hasArmaAmuletoMagico", true),
                java.util.Map.of("id", "item_3", "item", "Espada", "categoria", "armas", "hasArmaAmuletoMagico", true)
        )).build();

        ObjectNode delta = calculator.diff(last, proposed);

        assertTrue(delta.at("/items/Adaga/hasAcuideArma/new").asBoolean());
        assertTrue(delta.at("/items/Espada/hasAcuideArma").isMissingNode());
        assertTrue(delta.at("/items/Espada/hasArmaAmuletoMagico/new").asBoolean());
        assertTrue(delta.at("/items/Espada #2/hasArmaAmuletoMagico/new").asBoolean());
        assertTrue(delta.at("/items/item_1").isMissingNode());
    }
}
