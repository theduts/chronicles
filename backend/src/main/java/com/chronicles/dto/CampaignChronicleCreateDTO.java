package com.chronicles.dto;

import com.chronicles.validation.TextLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CampaignChronicleCreateDTO {

    @NotNull(message = "O número da sessão é obrigatório")
    private Integer sessionNumber;

    @NotBlank(message = "O título é obrigatório")
    @Size(max = TextLimits.SHORT, message = "O título não pode exceder 50 caracteres")
    private String title;

    private LocalDate sessionDate;

    @Size(max = TextLimits.SHORT, message = "O local não pode exceder 50 caracteres")
    private String location;

    @Size(max = TextLimits.SHORT, message = "A missão não pode exceder 50 caracteres")
    private String mission;

    @com.chronicles.media.StoredImageRef
    private String illustrationUrl;

    @NotBlank(message = "A narrativa é obrigatória")
    @Size(max = TextLimits.LONG, message = "A narrativa não pode exceder 50.000 caracteres")
    private String narrative;
}

