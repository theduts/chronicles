package com.chronicles.dto.character;

import com.chronicles.domain.jsonb.*;
import com.chronicles.validation.MaxJsonSize;
import com.chronicles.validation.TextLimits;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
@MaxJsonSize(bytes = TextLimits.SHEET_JSON_BYTES, message = "A ficha está grande demais para salvar. Remova textos longos ou itens em excesso.")
public class CharacterRequest {

    @NotBlank(message = "O nome do personagem é obrigatório")
    @Size(max = TextLimits.SHORT, message = "O nome do personagem não pode exceder 50 caracteres")
    private String name;

    @Size(max = TextLimits.SHORT, message = "O sexo não pode exceder 50 caracteres")
    private String sex;

    @Size(max = TextLimits.SHORT, message = "A raça não pode exceder 50 caracteres")
    private String race;

    @Size(max = TextLimits.SHORT, message = "O peso não pode exceder 50 caracteres")
    private String weight;

    @Size(max = TextLimits.SHORT, message = "A altura não pode exceder 50 caracteres")
    private String height;

    @Size(max = TextLimits.SHORT, message = "A idade não pode exceder 50 caracteres")
    private String age;

    @Size(max = TextLimits.SHORT, message = "A classe/kit não pode exceder 50 caracteres")
    private String classKit;

    @jakarta.validation.constraints.Min(value = 1, message = "O nível inicial do personagem deve ser no mínimo 1")
    @io.swagger.v3.oas.annotations.media.Schema(description = "Nível do personagem (mínimo 1)", example = "1")
    @Builder.Default
    private Integer level = 1;

    @jakarta.validation.constraints.Min(value = 0, message = "O XP não pode ser negativo")
    @io.swagger.v3.oas.annotations.media.Schema(description = "Pontos de experiência", example = "0")
    @Builder.Default
    private Integer xp = 0;

    private String portraitUrl;

    private CharacterAttributes attributes;
    private StatusPoints statusPoints;
    private Protection protection;

    private List<@Size(max = TextLimits.DESCRIPTION, message = "Cada aprimoramento pode ter no máximo 300 caracteres") String> aprimoramentosPositivos;
    private List<@Size(max = TextLimits.DESCRIPTION, message = "Cada aprimoramento pode ter no máximo 300 caracteres") String> aprimoramentosNegativos;

    @Size(max = TextLimits.DESCRIPTION, message = "A descrição dos efeitos não pode exceder 300 caracteres")
    private String descricaoEfeitos;

    private CampaignGenres campaignGenres;
    private List<SkillRow> skills;
    private Treasure treasure;
    private List<Object> items;

    @Size(max = TextLimits.LONG, message = "A história do personagem não pode exceder 50.000 caracteres")
    private String background;

    private Boolean isMagic;

    @JsonProperty("has_pending_magic_enchant")
    private Boolean hasPendingMagicEnchant;

    private List<Map<String, Object>> spells;

    @Size(max = TextLimits.SHORT, message = "O alinhamento não pode exceder 50 caracteres")
    private String alinhamento;

    private Map<String, Object> focusAllocation;
    private List<Map<String, Object>> armors;
    private Map<String, Object> armaPreferencialVinculo;
    private Map<String, Object> companionAnimal;
    private Map<String, Object> montariaEspecial;
    private Map<String, Object> familiar;

    private UUID campaignId;
}
