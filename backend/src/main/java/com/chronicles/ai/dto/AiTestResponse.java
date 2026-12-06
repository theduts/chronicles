package com.chronicles.ai.dto;

import com.chronicles.ai.AiProvider;

public record AiTestResponse(
        boolean ok,
        AiProvider provider,
        String model
) {}
