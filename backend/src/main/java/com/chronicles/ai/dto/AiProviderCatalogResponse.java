package com.chronicles.ai.dto;

import com.chronicles.ai.AiProvider;

import java.util.List;

public record AiProviderCatalogResponse(
        int maxImproveInputChars,
        List<ProviderItem> providers
) {
    public record ProviderItem(
            AiProvider id,
            String displayName,
            boolean recommended,
            String badge,
            String docsUrl,
            List<ModelItem> models
    ) {}

    public record ModelItem(
            String id,
            String label,
            String tier,
            boolean defaultModel
    ) {}
}
