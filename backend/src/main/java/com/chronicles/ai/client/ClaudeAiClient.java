package com.chronicles.ai.client;

import com.chronicles.ai.AiProvider;
import com.chronicles.ai.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

/**
 * Adapter para a Messages API da Anthropic (Claude).
 */
@Component
public class ClaudeAiClient implements AiProviderClient {

    private static final String ANTHROPIC_VERSION = "2023-06-01";

    private final RestClient restClient;
    private final AiProperties properties;
    private final AiUpstreamErrorTranslator errorTranslator;

    public ClaudeAiClient(
            @Qualifier("aiRestClientBuilder") RestClient.Builder restClientBuilder,
            AiProperties properties,
            AiUpstreamErrorTranslator errorTranslator
    ) {
        this.restClient = restClientBuilder.build();
        this.properties = properties;
        this.errorTranslator = errorTranslator;
    }

    @Override
    public boolean supports(AiProvider provider) {
        return provider == AiProvider.CLAUDE;
    }

    @Override
    public String generate(AiProvider provider, AiCompletionRequest request, String apiKey) {
        String url = properties.getClaudeBaseUrl() + "/v1/messages";

        Map<String, Object> body = Map.of(
                "model", request.model(),
                "max_tokens", request.maxOutputTokens(),
                "system", request.systemPrompt(),
                "messages", List.of(
                        Map.of("role", "user", "content", request.userPrompt())
                )
        );

        try {
            JsonNode response = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null) {
                throw errorTranslator.emptyResponse();
            }

            String stopReason = response.path("stop_reason").asText("");
            if ("refusal".equalsIgnoreCase(stopReason)) {
                throw errorTranslator.contentFiltered();
            }

            JsonNode content = response.path("content");
            if (!content.isArray() || content.isEmpty()) {
                throw errorTranslator.emptyResponse();
            }

            StringBuilder combined = new StringBuilder();
            for (JsonNode block : content) {
                if ("text".equalsIgnoreCase(block.path("type").asText(""))) {
                    String chunk = block.path("text").asText("");
                    if (!chunk.isEmpty()) {
                        combined.append(chunk);
                    }
                }
            }
            String result = combined.toString().trim();
            if (result.isEmpty()) {
                throw errorTranslator.emptyResponse();
            }
            return result;
        } catch (RestClientResponseException ex) {
            throw errorTranslator.translateHttpError(provider, ex);
        } catch (ResourceAccessException ex) {
            throw errorTranslator.translateNetworkError(provider, ex);
        }
    }
}
