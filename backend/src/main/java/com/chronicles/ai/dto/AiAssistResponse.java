package com.chronicles.ai.dto;

import com.chronicles.ai.AiProvider;

public record AiAssistResponse(
        String text,
        AiProvider provider,
        String model,
        int maxChars
) {}
