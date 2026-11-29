package com.chronicles.dto.bestiary;

import com.chronicles.validation.MaxJsonSize;
import com.chronicles.validation.TextLimits;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class BestiaryRequest {
    @NotBlank(message = "O nome do monstro/criatura é obrigatório")
    @Size(max = TextLimits.SHORT, message = "O nome não pode exceder 50 caracteres")
    private String name;

    @Builder.Default
    @Size(max = TextLimits.SHORT, message = "A categoria não pode exceder 50 caracteres")
    private String category = "MONSTRO";

    @Builder.Default
    private Integer pv = 1;

    @Builder.Default
    private Integer ip = 0;

    @Size(max = TextLimits.SHORT, message = "O deslocamento não pode exceder 50 caracteres")
    private String movement;

    @MaxJsonSize(bytes = TextLimits.DATA_JSON_BYTES)
    private java.util.Map<String, Object> attributes;

    @MaxJsonSize(bytes = TextLimits.DATA_JSON_BYTES)
    private java.util.List<Object> abilities;

    private UUID campaignId;
}

