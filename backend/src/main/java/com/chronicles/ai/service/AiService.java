package com.chronicles.ai.service;

import com.chronicles.ai.AiAssistMode;
import com.chronicles.ai.AiErrorCodes;
import com.chronicles.ai.AiProvider;
import com.chronicles.ai.client.AiCompletionRequest;
import com.chronicles.ai.client.AiProviderClient;
import com.chronicles.ai.config.AiProperties;
import com.chronicles.ai.dto.AiAssistRequest;
import com.chronicles.ai.dto.AiAssistResponse;
import com.chronicles.ai.dto.AiProviderCatalogResponse;
import com.chronicles.ai.dto.AiTestRequest;
import com.chronicles.ai.dto.AiTestResponse;
import com.chronicles.exception.CodedResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class AiService {

    private static final int MAX_API_KEY_LENGTH = 512;

    private final AiProperties properties;
    private final AiPromptBuilder promptBuilder;
    private final AiRateLimitService rateLimitService;
    private final List<AiProviderClient> clients;

    public AiService(
            AiProperties properties,
            AiPromptBuilder promptBuilder,
            AiRateLimitService rateLimitService,
            List<AiProviderClient> clients
    ) {
        this.properties = properties;
        this.promptBuilder = promptBuilder;
        this.rateLimitService = rateLimitService;
        this.clients = clients;
    }

    public AiProviderCatalogResponse getProviderCatalog() {
        List<AiProviderCatalogResponse.ProviderItem> items = new ArrayList<>();
        for (AiProvider provider : AiProvider.values()) {
            AiProperties.ProviderConfig cfg = properties.getProviders().get(provider);
            if (cfg == null) {
                continue;
            }
            List<AiProviderCatalogResponse.ModelItem> models = cfg.getModels() == null
                    ? List.of()
                    : cfg.getModels().stream()
                    .map(m -> new AiProviderCatalogResponse.ModelItem(
                            m.getId(),
                            m.getLabel(),
                            m.getTier(),
                            m.isDefaultModel()
                    ))
                    .toList();
            items.add(new AiProviderCatalogResponse.ProviderItem(
                    provider,
                    cfg.getDisplayName(),
                    cfg.isRecommended(),
                    cfg.getBadge(),
                    cfg.getDocsUrl(),
                    models
            ));
        }
        return new AiProviderCatalogResponse(properties.getMaxImproveInputChars(), items);
    }

    public AiTestResponse testConnection(UUID userId, AiTestRequest request, String rawApiKey) {
        // Regra 39: contabiliza rate limit antes de qualquer validação dispendiosa ou chamada externa
        rateLimitService.checkAndRecord(userId, AiRateLimitService.Action.TEST);

        String apiKey = requireValidApiKey(rawApiKey);
        String model = requireValidModel(request.getModel());
        AiProviderClient client = resolveClient(request.getProvider());

        AiCompletionRequest completionRequest = new AiCompletionRequest(
                model,
                "Responda apenas com a palavra OK.",
                "Teste de conexão. Responda OK.",
                16
        );
        client.generate(request.getProvider(), completionRequest, apiKey);

        return new AiTestResponse(true, request.getProvider(), model);
    }

    public AiAssistResponse assist(UUID userId, AiAssistRequest request, String rawApiKey) {
        // Regra 39: contabiliza rate limit antes de qualquer processamento ou chamada externa
        rateLimitService.checkAndRecord(userId, AiRateLimitService.Action.ASSIST);

        String apiKey = requireValidApiKey(rawApiKey);
        String model = requireValidModel(request.getModel());

        if (request.getMode() == AiAssistMode.IMPROVE) {
            if (request.getCurrentText() == null || request.getCurrentText().isBlank()) {
                throw new CodedResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Informe o texto atual para usar o modo Melhorar.",
                        AiErrorCodes.BAD_REQUEST
                );
            }
            if (request.getCurrentText().length() > properties.getMaxImproveInputChars()) {
                throw new CodedResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "O texto atual excede o limite máximo de " + properties.getMaxImproveInputChars() + " caracteres para melhoria com IA.",
                        AiErrorCodes.BAD_REQUEST
                );
            }
        }

        AiPromptBuilder.BuiltPrompt built = promptBuilder.build(
                request.getTargetType(),
                request.getMode(),
                request.getLength(),
                request.getTone(),
                request.getStyle(),
                request.getCurrentText(),
                request.getInstruction(),
                request.getContext(),
                properties.getMaxContextChars()
        );

        AiProviderClient client = resolveClient(request.getProvider());
        String generated = client.generate(
                request.getProvider(),
                new AiCompletionRequest(
                        model,
                        built.systemPrompt(),
                        built.userPrompt(),
                        built.maxOutputTokens()
                ),
                apiKey
        );

        if (generated.contains(AiPromptBuilder.OFF_TOPIC_SENTINEL)) {
            throw new CodedResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Sou um modelo treinado à assistência de escrita e/ou desbloqueio criativo das suas narrativas. Não posso te ajudar com essa tarefa. Não se esqueça que é a sua chave que está recebendo a cobrança, use com sabedoria!",
                    AiErrorCodes.OFF_TOPIC
            );
        }

        return new AiAssistResponse(
                generated,
                request.getProvider(),
                model,
                request.getTargetType().getMaxChars()
        );
    }

    private String requireValidApiKey(String rawApiKey) {
        if (rawApiKey == null || rawApiKey.isBlank() || rawApiKey.length() > MAX_API_KEY_LENGTH) {
            throw new CodedResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Informe uma chave de API válida nas Configurações de Assistente AI.",
                    AiErrorCodes.INVALID_API_KEY
            );
        }
        String trimmed = rawApiKey.trim();
        if (trimmed.indexOf('\r') >= 0 || trimmed.indexOf('\n') >= 0) {
            throw new CodedResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "A chave de API contém caracteres inválidos.",
                    AiErrorCodes.INVALID_API_KEY
            );
        }
        return trimmed;
    }

    private String requireValidModel(String model) {
        if (!promptBuilder.isValidModelId(model)) {
            throw new CodedResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Identificador de modelo inválido.",
                    AiErrorCodes.MODEL_NOT_FOUND
            );
        }
        return model.trim();
    }

    private AiProviderClient resolveClient(AiProvider provider) {
        return clients.stream()
                .filter(c -> c.supports(provider))
                .findFirst()
                .orElseThrow(() -> new CodedResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Provedor de IA não suportado.",
                        AiErrorCodes.BAD_REQUEST
                ));
    }
}
