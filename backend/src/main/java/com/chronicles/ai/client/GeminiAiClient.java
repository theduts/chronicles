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
 * Adapter para a REST API do Google Gemini.
 * Envia a chave EXCLUSIVAMENTE via header {@code x-goog-api-key} (nunca em query string).
 */
@Component
public class GeminiAiClient implements AiProviderClient {

    private final RestClient restClient;
    private final AiProperties properties;
    private final AiUpstreamErrorTranslator errorTranslator;

    public GeminiAiClient(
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
        return provider == AiProvider.GEMINI;
    }

    @Override
    public String generate(AiProvider provider, AiCompletionRequest request, String apiKey) {
        String url = properties.getGeminiBaseUrl() + "/v1beta/models/{model}:generateContent";

        Map<String, Object> body = Map.of(
                "system_instruction", Map.of(
                        "parts", List.of(Map.of("text", request.systemPrompt()))
                ),
                "contents", List.of(
                        Map.of(
                                "role", "user",
                                "parts", List.of(Map.of("text", request.userPrompt()))
                        )
                ),
                "generationConfig", Map.of(
                        "maxOutputTokens", request.maxOutputTokens()
                )
        );

        try {
            JsonNode response = restClient.post()
                    .uri(url, request.model())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("x-goog-api-key", apiKey)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null) {
                throw errorTranslator.emptyResponse();
            }

            String blockReason = response.path("promptFeedback").path("blockReason").asText("");
            if (!blockReason.isEmpty()) {
                throw errorTranslator.contentFiltered();
            }

            JsonNode candidates = response.path("candidates");
            if (!candidates.isArray() || candidates.isEmpty()) {
                throw errorTranslator.emptyResponse();
            }

            JsonNode first = candidates.get(0);
            String finishReason = first.path("finishReason").asText("");
            if ("SAFETY".equalsIgnoreCase(finishReason)
                    || "BLOCKLIST".equalsIgnoreCase(finishReason)
                    || "PROHIBITED_CONTENT".equalsIgnoreCase(finishReason)) {
                throw errorTranslator.contentFiltered();
            }

            JsonNode parts = first.path("content").path("parts");
            if (!parts.isArray() || parts.isEmpty()) {
                throw errorTranslator.emptyResponse();
            }

            StringBuilder combined = new StringBuilder();
            for (JsonNode part : parts) {
                String chunk = part.path("text").asText("");
                if (!chunk.isEmpty()) {
                    combined.append(chunk);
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
