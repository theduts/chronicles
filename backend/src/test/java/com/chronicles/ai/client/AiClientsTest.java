package com.chronicles.ai.client;

import com.chronicles.ai.AiErrorCodes;
import com.chronicles.ai.AiProvider;
import com.chronicles.ai.config.AiProperties;
import com.chronicles.exception.CodedResponseStatusException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AiClientsTest {

    private static final String SECRET_KEY = "sk-super-secret-never-leak-9999";

    @Test
    void geminiClientShouldUseHeaderNeverQueryParamAndParseResponse() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AiProperties props = new AiProperties();
        GeminiAiClient client = new GeminiAiClient(builder, props, new AiUpstreamErrorTranslator());

        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", SECRET_KEY))
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":\"História gerada.\"}]}}]}",
                        MediaType.APPLICATION_JSON
                ));

        String result = client.generate(
                AiProvider.GEMINI,
                new AiCompletionRequest("gemini-2.5-flash", "sys", "usr", 200),
                SECRET_KEY
        );

        assertThat(result).isEqualTo("História gerada.");
        server.verify();
    }

    @Test
    void geminiClientShouldTranslateSafetyBlockTo422ContentFiltered() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GeminiAiClient client = new GeminiAiClient(builder, new AiProperties(), new AiUpstreamErrorTranslator());

        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"))
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}",
                        MediaType.APPLICATION_JSON
                ));

        assertThatThrownBy(() -> client.generate(
                AiProvider.GEMINI,
                new AiCompletionRequest("gemini-2.5-flash", "sys", "usr", 200),
                SECRET_KEY
        ))
                .isInstanceOf(CodedResponseStatusException.class)
                .satisfies(ex -> {
                    CodedResponseStatusException coded = (CodedResponseStatusException) ex;
                    assertThat(coded.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(coded.getCode()).isEqualTo(AiErrorCodes.CONTENT_FILTERED);
                    assertThat(coded.getMessage()).doesNotContain(SECRET_KEY);
                });
    }

    @Test
    void openAiCompatibleClientShouldServeOpenAiAndGrokAndNeverReturn401() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OpenAiCompatibleClient client = new OpenAiCompatibleClient(builder, new AiProperties(), new AiUpstreamErrorTranslator());

        server.expect(requestTo("https://api.x.ai/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + SECRET_KEY))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"Texto Grok.\"}}]}",
                        MediaType.APPLICATION_JSON
                ));

        server.expect(requestTo("https://api.openai.com/v1/chat/completions"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + SECRET_KEY))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Incorrect API key\"}}"));

        String grokResult = client.generate(
                AiProvider.GROK,
                new AiCompletionRequest("grok-3", "sys", "usr", 200),
                SECRET_KEY
        );
        assertThat(grokResult).isEqualTo("Texto Grok.");

        assertThatThrownBy(() -> client.generate(
                AiProvider.OPENAI,
                new AiCompletionRequest("gpt-4.1-mini", "sys", "usr", 200),
                SECRET_KEY
        ))
                .isInstanceOf(CodedResponseStatusException.class)
                .satisfies(ex -> {
                    CodedResponseStatusException coded = (CodedResponseStatusException) ex;
                    // Nunca 401 para não derrubar sessão no frontend
                    assertThat(coded.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(coded.getCode()).isEqualTo(AiErrorCodes.INVALID_API_KEY);
                    assertThat(coded.getMessage()).doesNotContain(SECRET_KEY);
                });

        server.verify();
    }

    @Test
    void claudeClientShouldSendAnthropicHeadersAndTranslateQuota429To422() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ClaudeAiClient client = new ClaudeAiClient(builder, new AiProperties(), new AiUpstreamErrorTranslator());

        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-api-key", SECRET_KEY))
                .andExpect(header("anthropic-version", "2023-06-01"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"type\":\"rate_limit_error\"}}"));

        assertThatThrownBy(() -> client.generate(
                AiProvider.CLAUDE,
                new AiCompletionRequest("claude-sonnet-4-5", "sys", "usr", 200),
                SECRET_KEY
        ))
                .isInstanceOf(CodedResponseStatusException.class)
                .satisfies(ex -> {
                    CodedResponseStatusException coded = (CodedResponseStatusException) ex;
                    assertThat(coded.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(coded.getCode()).isEqualTo(AiErrorCodes.QUOTA_EXCEEDED);
                    assertThat(coded.getMessage()).doesNotContain(SECRET_KEY);
                });

        server.verify();
    }
}
