package com.chronicles.ai.client;

import com.chronicles.ai.AiProvider;
import com.chronicles.ai.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

/**
 * Adapter único para provedores compatíveis com a Chat Completions API da OpenAI (OpenAI e xAI Grok).
 */
@Component
public class OpenAiCompatibleClient implements AiProviderClient {

    private final RestClient restClient;
    private final AiProperties properties;
    private final AiUpstreamErrorTranslator errorTranslator;

    public OpenAiCompatibleClient(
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
        return provider == AiProvider.OPENAI || provider == AiProvider.GROK;
    }

    @Override
    public String generate(AiProvider provider, AiCompletionRequest request, String apiKey) {
        String baseUrl = provider == AiProvider.GROK
                ? properties.getGrokBaseUrl()
                : properties.getOpenaiBaseUrl();
        String url = baseUrl + "/v1/chat/completions";

        Map<String, Object> body = Map.of(
                "model", request.model(),
                "max_tokens", request.maxOutputTokens(),
                "messages", List.of(
                        Map.of("role", "system", "content", request.systemPrompt()),
                        Map.of("role", "user", "content", request.userPrompt())
                )
        );

        try {
            JsonNode response = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null) {
                throw errorTranslator.emptyResponse();
            }

            JsonNode choices = response.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                throw errorTranslator.emptyResponse();
            }

            JsonNode first = choices.get(0);
            String finishReason = first.path("finish_reason").asText("");
            if ("content_filter".equalsIgnoreCase(finishReason)) {
                throw errorTranslator.contentFiltered();
            }

            String text = first.path("message").path("content").asText("").trim();
            if (text.isEmpty()) {
                throw errorTranslator.emptyResponse();
            }
            return text;
        } catch (RestClientResponseException ex) {
            throw errorTranslator.translateHttpError(provider, ex);
        } catch (ResourceAccessException ex) {
            throw errorTranslator.translateNetworkError(provider, ex);
        }
    }
}
