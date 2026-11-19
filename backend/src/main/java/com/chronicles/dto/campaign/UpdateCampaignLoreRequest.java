package com.chronicles.dto.campaign;

import com.chronicles.validation.TextLimits;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateCampaignLoreRequest {

    @Size(max = TextLimits.LONG, message = "A história da campanha não pode exceder 50.000 caracteres")
    private String lore;
}
