package com.chronicles.ai.controller;

import com.chronicles.ai.AiErrorCodes;
import com.chronicles.ai.AiProvider;
import com.chronicles.ai.client.AiCompletionRequest;
import com.chronicles.ai.client.GeminiAiClient;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.exception.CodedResponseStatusException;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AiControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @MockBean
    private GeminiAiClient geminiAiClient;

    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (UUID id : createdUserIds) {
            userRepository.deleteById(id);
        }
        createdUserIds.clear();
    }

    private String createUserAndToken() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = User.builder()
                .username("aiuser_" + suffix)
                .email("aiuser_" + suffix + "@chronicles.test")
                .passwordHash(passwordEncoder.encode("secret-pass-123"))
                .role(Role.ROLE_USER)
                .isActive(true)
                .build();
        User saved = userRepository.save(user);
        createdUserIds.add(saved.getId());
        return jwtService.generateToken(saved);
    }

    @Test
    void shouldRequireAuthenticationAndReturnProviderCatalog() throws Exception {
        mockMvc.perform(get("/api/ai/providers"))
                .andExpect(status().isForbidden());

        String token = createUserAndToken();
        mockMvc.perform(get("/api/ai/providers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxImproveInputChars").value(15000))
                .andExpect(jsonPath("$.providers.length()").value(4))
                .andExpect(jsonPath("$.providers[0].id").value("GEMINI"))
                .andExpect(jsonPath("$.providers[0].recommended").value(true));
    }

    @Test
    void shouldAllowCorsPreflightForCustomAiHeader() throws Exception {
        mockMvc.perform(options("/api/ai/assist")
                        .header(HttpHeaders.ORIGIN, "http://localhost:4000")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Content-Type, X-AI-Api-Key"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, org.hamcrest.Matchers.containsString("X-AI-Api-Key")));
    }

    @Test
    void shouldReturn422WhenApiKeyMissingOrRejectedByProviderNever401() throws Exception {
        String token = createUserAndToken();

        // Chave ausente -> 422 AI_INVALID_API_KEY
        mockMvc.perform(post("/api/ai/test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"GEMINI\",\"model\":\"gemini-2.5-flash\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(AiErrorCodes.INVALID_API_KEY));

        // Chave recusada pelo provedor -> 422 AI_INVALID_API_KEY
        when(geminiAiClient.supports(AiProvider.GEMINI)).thenReturn(true);
        when(geminiAiClient.generate(eq(AiProvider.GEMINI), any(AiCompletionRequest.class), eq("bad-key")))
                .thenThrow(new CodedResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Recusada", AiErrorCodes.INVALID_API_KEY));

        mockMvc.perform(post("/api/ai/test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(AiController.API_KEY_HEADER, "bad-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"GEMINI\",\"model\":\"gemini-2.5-flash\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(AiErrorCodes.INVALID_API_KEY));
    }

    @Test
    void shouldAssistSuccessfullyAndRejectOversizedImproveTextWith400() throws Exception {
        String token = createUserAndToken();
        when(geminiAiClient.supports(AiProvider.GEMINI)).thenReturn(true);
        when(geminiAiClient.generate(eq(AiProvider.GEMINI), any(AiCompletionRequest.class), eq("valid-key")))
                .thenReturn("Varek, o ferreiro taciturno da fronteira.");

        mockMvc.perform(post("/api/ai/assist")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(AiController.API_KEY_HEADER, "valid-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "provider": "GEMINI",
                                  "model": "gemini-2.5-flash",
                                  "targetType": "NPC_DESCRIPTION",
                                  "mode": "GENERATE",
                                  "length": "MEDIUM",
                                  "tone": "DARK",
                                  "style": "DESCRIPTIVE",
                                  "context": { "nome": "Varek" }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Varek, o ferreiro taciturno da fronteira."))
                .andExpect(jsonPath("$.maxChars").value(300));

        // Texto > 15.000 chars em IMPROVE -> 400
        String huge = "a".repeat(15_001);
        mockMvc.perform(post("/api/ai/assist")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(AiController.API_KEY_HEADER, "valid-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"GEMINI\",\"model\":\"gemini-2.5-flash\",\"targetType\":\"CHARACTER_BACKGROUND\",\"mode\":\"IMPROVE\",\"currentText\":\"" + huge + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldInterceptOffTopicSentinelWith422AndCustomMessage() throws Exception {
        String token = createUserAndToken();
        when(geminiAiClient.supports(AiProvider.GEMINI)).thenReturn(true);
        when(geminiAiClient.generate(eq(AiProvider.GEMINI), any(AiCompletionRequest.class), eq("valid-key")))
                .thenReturn("[[CHRONICLES_OFF_TOPIC]]");

        mockMvc.perform(post("/api/ai/assist")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(AiController.API_KEY_HEADER, "valid-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "provider": "GEMINI",
                                  "model": "gemini-2.5-flash",
                                  "targetType": "CHARACTER_BACKGROUND",
                                  "mode": "GENERATE",
                                  "instruction": "Me dê uma receita de bolo de cenoura"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(AiErrorCodes.OFF_TOPIC))
                .andExpect(jsonPath("$.detail").value(
                        "Sou um modelo treinado à assistência de escrita e/ou desbloqueio criativo das suas narrativas. Não posso te ajudar com essa tarefa. Não se esqueça que é a sua chave que está recebendo a cobrança, use com sabedoria!"
                ));
    }
}
