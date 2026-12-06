package com.chronicles.ai.dto;

import com.chronicles.ai.AiProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;

@Getter
public class AiTestRequest {

    @NotNull(message = "Selecione um provedor de IA.")
    private AiProvider provider;

    @NotBlank(message = "Informe o modelo de IA.")
    @Size(max = 100, message = "O identificador do modelo excede o limite de 100 caracteres.")
    private String model;

    public void setProvider(AiProvider provider) {
        this.provider = provider;
    }

    public void setModel(String model) {
        this.model = model != null ? model.trim() : null;
    }
}
