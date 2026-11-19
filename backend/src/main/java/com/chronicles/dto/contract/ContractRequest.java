package com.chronicles.dto.contract;

import com.chronicles.validation.TextLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ContractRequest {
    @NotNull(message = "O ID da campanha é obrigatório")
    private UUID campaignId;

    @NotBlank(message = "O título da missão/contrato é obrigatório")
    @Size(max = TextLimits.SHORT, message = "O título não pode exceder 50 caracteres")
    private String title;

    @Size(max = TextLimits.DESCRIPTION, message = "A descrição não pode exceder 300 caracteres")
    private String description;

    @Size(max = TextLimits.CONTRACT_STATUS, message = "O status não pode exceder 20 caracteres")
    private String status;

    private Boolean hasReward;
    private Integer rewardValue;

    @Size(max = TextLimits.CURRENCY, message = "A moeda não pode exceder 10 caracteres")
    private String currency;

    @Size(max = TextLimits.REWARD_ITEM, message = "O item de recompensa não pode exceder 100 caracteres")
    private String rewardItem;
}

