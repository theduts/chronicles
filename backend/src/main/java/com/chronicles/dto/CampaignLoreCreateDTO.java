package com.chronicles.dto;

import com.chronicles.validation.MaxJsonSize;
import com.chronicles.validation.TextLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CampaignLoreCreateDTO {

    @NotBlank(message = "A categoria é obrigatória")
    @Size(max = TextLimits.SHORT, message = "A categoria não pode exceder 50 caracteres")
    private String category;

    @NotBlank(message = "O título é obrigatório")
    @Size(max = TextLimits.SHORT, message = "O título não pode exceder 50 caracteres")
    private String title;

    @Size(max = TextLimits.DESCRIPTION, message = "A descrição não pode exceder 300 caracteres")
    private String description;

    @com.chronicles.media.StoredImageRef
    private String imageUrl;

    @Builder.Default
    private Boolean isVisible = true;

    @MaxJsonSize(bytes = TextLimits.DATA_JSON_BYTES)
    private Map<String, Object> data;
}

