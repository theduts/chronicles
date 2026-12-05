package com.chronicles.dto.character;

import com.chronicles.validation.TextLimits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CharacterLiveStatsRequest {

    @Min(value = 0, message = "Dano sofrido não pode ser negativo")
    private Integer vidaDanoSofrido;

    @Min(value = 0, message = "Gasto de sanidade não pode ser negativo")
    private Integer sanidadeGasto;

    @Min(value = 0, message = "Gasto de heroísmo não pode ser negativo")
    private Integer heroismoGasto;

    @Min(value = 0, message = "Gasto de magia não pode ser negativo")
    private Integer magiaGasto;

    @Min(value = 0, message = "Gasto de fé não pode ser negativo")
    private Integer feGasto;

    @Min(value = 0, message = "Quantidade de ouro não pode ser negativa")
    private Integer treasureOuro;

    @Min(value = 0, message = "Quantidade de prata não pode ser negativa")
    private Integer treasurePrata;

    @Min(value = 0, message = "Quantidade de bronze não pode ser negativa")
    private Integer treasureBronze;

    @Size(max = TextLimits.DESCRIPTION, message = "A descrição dos efeitos não pode exceder 300 caracteres")
    private String descricaoEfeitos;

    /** Itens livres da mochila (não altera armas/armaduras ativas). */
    private List<Object> backpackItems;

    /** Alterna vestir/desvestir uma armadura ou escudo já existente na ficha, respeitando a regra de 1 item por slot. */
    @Valid
    private ArmorEquipToggle armorEquipToggle;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ArmorEquipToggle {
        @NotBlank(message = "Identificador da armadura é obrigatório")
        private String armorId;

        @NotNull(message = "Estado de equipamento é obrigatório")
        private Boolean equipped;
    }
}
