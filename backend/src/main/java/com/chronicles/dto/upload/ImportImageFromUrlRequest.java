package com.chronicles.dto.upload;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record ImportImageFromUrlRequest(
        @NotBlank(message = "Informe o link da imagem.")
        @Size(max = 2048, message = "Link longo demais.")
        String url,

        UUID campaignId
) {
}
