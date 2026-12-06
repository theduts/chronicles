package com.chronicles.ai.client;

import com.chronicles.ai.AiProvider;

public interface AiProviderClient {

    boolean supports(AiProvider provider);

    String generate(AiProvider provider, AiCompletionRequest request, String apiKey);
}
