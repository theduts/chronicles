package com.chronicles.dto.campaign;

import com.chronicles.validation.TextLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CampaignRequest {
    @NotBlank(message = "O nome da campanha é obrigatório")
    @Size(max = TextLimits.SHORT, message = "O nome da campanha não pode exceder 50 caracteres")
    private String name;

    @Size(max = TextLimits.SHORT, message = "O subtítulo não pode exceder 50 caracteres")
    private String subtitulo;

    @Size(max = TextLimits.SHORT, message = "O universo não pode exceder 50 caracteres")
    private String universo;

    @Size(max = TextLimits.SHORT, message = "O ato atual não pode exceder 50 caracteres")
    private String currentAct;

    @Size(max = TextLimits.LONG, message = "A história da campanha não pode exceder 50.000 caracteres")
    private String lore;

    @com.chronicles.media.StoredImageRef
    @com.fasterxml.jackson.annotation.JsonAlias({"illustrationUrl", "ilustration_url", "illustration_url"})
    private String ilustracao;
}
