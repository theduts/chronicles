package com.chronicles.ai.client;

import com.chronicles.ai.AiErrorCodes;
import com.chronicles.ai.AiProvider;
import com.chronicles.exception.CodedResponseStatusException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.net.SocketTimeoutException;
import java.util.Locale;

/**
 * Traduz erros vindos dos provedores externos de IA para códigos HTTP semânticos do Chronicles.
 * Regra crítica: NUNCA retornar HTTP 401 (o interceptor global do frontend desloga o usuário em 401)
 * e NUNCA vazar a chave da API em logs ou mensagens de erro.
 */
@Slf4j
@Component
public class AiUpstreamErrorTranslator {

    public CodedResponseStatusException translateHttpError(
            AiProvider provider,
            RestClientResponseException ex
    ) {
        int status = ex.getStatusCode().value();
        String bodyLower = ex.getResponseBodyAsString() != null
                ? ex.getResponseBodyAsString().toLowerCase(Locale.ROOT)
                : "";

        log.warn("AI provider {} returned HTTP {}", provider, status);

        if (status == 401 || status == 403) {
            return new CodedResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "A chave de API informada foi recusada pelo provedor (" + provider.name() + "). Verifique se a chave está correta e ativa.",
                    AiErrorCodes.INVALID_API_KEY
            );
        }

        if (status == 404 || (status == 400 && (bodyLower.contains("model") && (bodyLower.contains("not found") || bodyLower.contains("does not exist") || bodyLower.contains("invalid model"))))) {
            return new CodedResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "O modelo selecionado não está disponível ou não foi encontrado para sua conta neste provedor.",
                    AiErrorCodes.MODEL_NOT_FOUND
            );
        }

        if (status == 429 || bodyLower.contains("quota") || bodyLower.contains("insufficient_quota") || bodyLower.contains("credit balance")) {
            return new CodedResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Limite de uso ou cota de créditos do provedor atingido. Aguarde alguns instantes ou verifique seu saldo no provedor.",
                    AiErrorCodes.QUOTA_EXCEEDED
            );
        }

        if (status == 400 && (bodyLower.contains("api key") || bodyLower.contains("api_key_invalid") || bodyLower.contains("invalid_api_key"))) {
            return new CodedResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "A chave de API informada é inválida para este provedor.",
                    AiErrorCodes.INVALID_API_KEY
            );
        }

        if (status == 400) {
            return new CodedResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "O provedor de IA recusou a solicitação. Verifique o modelo selecionado e o tamanho do texto.",
                    AiErrorCodes.BAD_REQUEST
            );
        }

        if (status >= 500) {
            return new CodedResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "O provedor de IA está temporariamente indisponível. Tente novamente em instantes.",
                    AiErrorCodes.PROVIDER_UNAVAILABLE
            );
        }

        return new CodedResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Não foi possível concluir a chamada ao provedor de IA.",
                AiErrorCodes.PROVIDER_UNAVAILABLE
        );
    }

    public CodedResponseStatusException translateNetworkError(AiProvider provider, ResourceAccessException ex) {
        boolean isTimeout = isTimeoutCause(ex);
        log.warn("AI provider {} network failure (timeout={})", provider, isTimeout);

        if (isTimeout) {
            return new CodedResponseStatusException(
                    HttpStatus.GATEWAY_TIMEOUT,
                    "O provedor de IA demorou demais para responder. Tente um texto mais curto ou um modelo mais rápido.",
                    AiErrorCodes.TIMEOUT
            );
        }

        return new CodedResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Não foi possível conectar ao provedor de IA no momento. Tente novamente em instantes.",
                AiErrorCodes.PROVIDER_UNAVAILABLE
        );
    }

    public CodedResponseStatusException contentFiltered() {
        return new CodedResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "O provedor de IA bloqueou a geração pelos filtros de segurança de conteúdo. Tente ajustar a instrução ou o tom.",
                AiErrorCodes.CONTENT_FILTERED
        );
    }

    public CodedResponseStatusException emptyResponse() {
        return new CodedResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "O provedor de IA retornou uma resposta vazia. Tente novamente.",
                AiErrorCodes.PROVIDER_UNAVAILABLE
        );
    }

    private static boolean isTimeoutCause(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof SocketTimeoutException) {
                return true;
            }
            String msg = cursor.getMessage();
            if (msg != null && msg.toLowerCase(Locale.ROOT).contains("timed out")) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }
}
