package com.chronicles.dto;

import com.chronicles.media.StoredImageRef;
import com.chronicles.validation.MaxJsonSize;
import com.chronicles.validation.TextLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CampaignNpcCreateDTO {

    @NotBlank(message = "O nome do NPC é obrigatório")
    @Size(max = TextLimits.SHORT, message = "O nome não pode exceder 50 caracteres")
    private String name;

    @Size(max = TextLimits.SHORT, message = "A raça não pode exceder 50 caracteres")
    private String race;

    @Size(max = TextLimits.SHORT, message = "A ocupação não pode exceder 50 caracteres")
    private String occupation;

    @Size(max = TextLimits.DESCRIPTION, message = "A descrição não pode exceder 300 caracteres")
    private String description;

    @Size(max = TextLimits.DESCRIPTION, message = "As anotações não podem exceder 300 caracteres")
    private String notes;

    @StoredImageRef
    private String portraitUrl;

    @Builder.Default
    private Boolean isPersona = false;

    @MaxJsonSize(bytes = TextLimits.DATA_JSON_BYTES)
    private java.util.Map<String, Object> data;

    @Builder.Default
    private Boolean isTemplate = false;
}

