package com.chronicles.exception;

import lombok.extern.slf4j.Slf4j;
import jakarta.servlet.http.HttpServletRequest;
import com.chronicles.ai.service.AiRateLimitService;
import com.chronicles.domain.User;
import com.chronicles.security.ClientIpResolver;
import com.chronicles.service.LoginRateLimitService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @Autowired
    private LoginRateLimitService loginRateLimitService;

    @Autowired
    private ClientIpResolver clientIpResolver;

    @Autowired(required = false)
    private AiRateLimitService aiRateLimitService;

    /**
     * Entrada do Spring para erros de validação de corpo. Requisições de login inválidas (400) contam na camada
     * por IP do rate limit (regra 39 do AGENTS.md); a resposta em si vem de {@link #handleValidationException}.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String uri = request.getRequestURI();
        if ("/api/auth/login".equals(uri)) {
            loginRateLimitService.recordInvalidRequest(clientIpResolver.resolve(request));
        } else {
            recordAiInvalidRequestIfApplicable(uri);
        }
        return handleValidationException(ex);
    }

    public ProblemDetail handleValidationException(MethodArgumentNotValidException ex) {
        String detail = "Erro de validação nos campos informados";
        if (ex.getBindingResult().getGlobalErrors() != null && !ex.getBindingResult().getGlobalErrors().isEmpty()) {
            detail = ex.getBindingResult().getGlobalErrors().get(0).getDefaultMessage();
        }

        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                detail
        );
        problemDetail.setTitle("Requisição Inválida");
        problemDetail.setType(URI.create("https://chronicles.rpg/errors/validation-error"));
        problemDetail.setProperty("timestamp", Instant.now());

        Map<String, String> errors = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.put(error.getField(), error.getDefaultMessage());
        }
        problemDetail.setProperty("errors", errors);
        return problemDetail;
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ProblemDetail handleBadCredentials(BadCredentialsException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED,
                "E-mail ou senha inválidos"
        );
        problemDetail.setTitle("Credenciais Inválidas");
        problemDetail.setType(URI.create("https://chronicles.rpg/errors/invalid-credentials"));
        problemDetail.setProperty("timestamp", Instant.now());
        return problemDetail;
    }

    @ExceptionHandler(UsernameNotFoundException.class)
    public ProblemDetail handleUsernameNotFound(UsernameNotFoundException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND,
                ex.getMessage()
        );
        problemDetail.setTitle("Usuário Não Encontrado");
        problemDetail.setType(URI.create("https://chronicles.rpg/errors/user-not-found"));
        problemDetail.setProperty("timestamp", Instant.now());
        return problemDetail;
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail handleResponseStatusException(ResponseStatusException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                ex.getStatusCode(),
                ex.getReason() != null ? ex.getReason() : ex.getMessage()
        );
        problemDetail.setTitle(ex.getStatusCode().toString());
        problemDetail.setProperty("timestamp", Instant.now());
        if (ex instanceof CodedResponseStatusException coded) {
            problemDetail.setProperty("code", coded.getCode());
        }
        return problemDetail;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        String message = ex.getMostSpecificCause() != null ? ex.getMostSpecificCause().getMessage() : ex.getMessage();
        String lower = message != null ? message.toLowerCase(Locale.ROOT) : "";

        if (lower.contains("ux_users_username_lower") || lower.contains("users_username")) {
            ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT,
                    "Este nome de usuário já está em uso."
            );
            pd.setTitle("Conflito de Dados");
            pd.setType(URI.create("https://chronicles.rpg/errors/conflict"));
            pd.setProperty("timestamp", Instant.now());
            return pd;
        }
        if (lower.contains("idx_users_email_lower") || lower.contains("users_email")) {
            ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT,
                    "Este e-mail já está em uso."
            );
            pd.setTitle("Conflito de Dados");
            pd.setType(URI.create("https://chronicles.rpg/errors/conflict"));
            pd.setProperty("timestamp", Instant.now());
            return pd;
        }
        if (lower.contains("duplicate key") || lower.contains("unique constraint") || lower.contains("23505")) {
            ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT,
                    "Este registro já existe."
            );
            pd.setTitle("Conflito de Dados");
            pd.setType(URI.create("https://chronicles.rpg/errors/conflict"));
            pd.setProperty("timestamp", Instant.now());
            return pd;
        }

        log.error("Unhandled DataIntegrityViolationException", ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Ocorreu um erro interno inesperado"
        );
        pd.setTitle("Erro Interno do Servidor");
        pd.setType(URI.create("https://chronicles.rpg/errors/internal-error"));
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgumentException(IllegalArgumentException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                ex.getMessage()
        );
        problemDetail.setTitle("Argumento Inválido");
        problemDetail.setType(URI.create("https://chronicles.rpg/errors/bad-argument"));
        problemDetail.setProperty("timestamp", Instant.now());
        return problemDetail;
    }

    // Returns ResponseEntity<ProblemDetail> specifically to carry the numeric Retry-After HTTP header
    @ExceptionHandler(LoginRateLimitException.class)
    public ResponseEntity<ProblemDetail> handleLoginRateLimit(LoginRateLimitException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.TOO_MANY_REQUESTS,
                "Muitas tentativas de login. Tente novamente em instantes."
        );
        problemDetail.setTitle("Bloqueio Temporário");
        problemDetail.setType(URI.create("https://chronicles.rpg/errors/rate-limited"));
        problemDetail.setProperty("timestamp", Instant.now());
        problemDetail.setProperty("retryAfterSeconds", ex.getRetryAfterSeconds());

        return ResponseEntity
                .status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(problemDetail);
    }

    // 429 genérico desta fase (convites e /join): mensagem e Retry-After vêm da exceção
    @ExceptionHandler(RateLimitedActionException.class)
    public ResponseEntity<ProblemDetail> handleRateLimitedAction(RateLimitedActionException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.TOO_MANY_REQUESTS,
                ex.getDetail()
        );
        problemDetail.setTitle("Bloqueio Temporário");
        problemDetail.setType(URI.create("https://chronicles.rpg/errors/rate-limited"));
        problemDetail.setProperty("timestamp", Instant.now());
        problemDetail.setProperty("retryAfterSeconds", ex.getRetryAfterSeconds());
        if (ex.getCode() != null) {
            problemDetail.setProperty("code", ex.getCode());
        }

        return ResponseEntity
                .status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(problemDetail);
    }

    /** UUID malformado em {id}/?userId= e afins: erro do cliente, não 500 (WR-05). */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Valor inválido para o parâmetro '" + ex.getName() + "'"
        );
        problemDetail.setTitle("Requisição Inválida");
        problemDetail.setType(URI.create("https://chronicles.rpg/errors/bad-argument"));
        problemDetail.setProperty("timestamp", Instant.now());
        return problemDetail;
    }

    /** Corpo ausente ou JSON ilegível: erro do cliente, não 500 (WR-05). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request) {
        if (request != null) {
            recordAiInvalidRequestIfApplicable(request.getRequestURI());
        }
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Corpo da requisição ausente ou inválido"
        );
        problemDetail.setTitle("Requisição Inválida");
        problemDetail.setType(URI.create("https://chronicles.rpg/errors/bad-argument"));
        problemDetail.setProperty("timestamp", Instant.now());
        return problemDetail;
    }

    private void recordAiInvalidRequestIfApplicable(String uri) {
        if (aiRateLimitService == null || uri == null) {
            return;
        }
        AiRateLimitService.Action action = null;
        if ("/api/ai/assist".equals(uri)) {
            action = AiRateLimitService.Action.ASSIST;
        } else if ("/api/ai/test".equals(uri)) {
            action = AiRateLimitService.Action.TEST;
        }
        if (action == null) {
            return;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof User user && user.getId() != null) {
            aiRateLimitService.recordInvalidRequest(user.getId(), action);
        }
    }

    /**
     * Erros de protocolo do próprio framework (405, 415, 406, parâmetro obrigatório ausente, recurso estático
     * inexistente). Todos implementam ErrorResponse: o status e o corpo vêm da exceção, sem virar 500 (WR-05).
     */
    @ExceptionHandler({
            HttpRequestMethodNotSupportedException.class,
            HttpMediaTypeNotSupportedException.class,
            HttpMediaTypeNotAcceptableException.class,
            MissingServletRequestParameterException.class,
            NoResourceFoundException.class
    })
    public ResponseEntity<ProblemDetail> handleFrameworkClientError(Exception ex) {
        return toResponseEntity((ErrorResponse) ex);
    }

    /** Upload acima do limite do multipart: 413 para o cliente, não 500 com erro no log (IN-02). */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "O arquivo enviado excede o tamanho máximo permitido"
        );
        problemDetail.setTitle("Arquivo Muito Grande");
        problemDetail.setType(URI.create("https://chronicles.rpg/errors/payload-too-large"));
        problemDetail.setProperty("timestamp", Instant.now());
        return problemDetail;
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleGenericException(Exception ex) {
        // Qualquer outra exceção do Spring que já carrega status e corpo (parte multipart ausente, binding,
        // variável de caminho, validação de método...) mantém o status dela em vez de virar 500 (IN-02).
        if (ex instanceof ErrorResponse errorResponse && !errorResponse.getStatusCode().is5xxServerError()) {
            return toResponseEntity(errorResponse);
        }

        // Sem este log o 500 some do servidor; a mensagem fica só no log, nunca vai ao cliente (WR-05).
        log.error("Unhandled exception", ex);
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Ocorreu um erro interno inesperado"
        );
        problemDetail.setTitle("Erro Interno do Servidor");
        problemDetail.setType(URI.create("https://chronicles.rpg/errors/internal-error"));
        problemDetail.setProperty("timestamp", Instant.now());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(problemDetail);
    }

    private static ResponseEntity<ProblemDetail> toResponseEntity(ErrorResponse errorResponse) {
        return ResponseEntity
                .status(errorResponse.getStatusCode())
                .headers(errorResponse.getHeaders())
                .body(errorResponse.getBody());
    }
}
