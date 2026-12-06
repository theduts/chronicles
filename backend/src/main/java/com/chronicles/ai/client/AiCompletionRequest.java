package com.chronicles.ai.client;

public record AiCompletionRequest(
        String model,
        String systemPrompt,
        String userPrompt,
        int maxOutputTokens
) {}
