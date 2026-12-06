package com.chronicles.service;

import com.chronicles.domain.CredentialChangeAttempt;
import com.chronicles.domain.CredentialChangeAttemptId;
import com.chronicles.domain.PasswordResetToken;
import com.chronicles.domain.User;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.mail.BackgroundDispatcher;
import com.chronicles.mail.EmailService;
import com.chronicles.repository.CredentialChangeAttemptRepository;
import com.chronicles.repository.LoginAttemptRepository;
import com.chronicles.repository.PasswordResetTokenRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.validation.PasswordPolicyValidator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Recuperação de senha por e-mail (decisions/recuperacao_senha.md).
 *
 * <p>Pedido ({@link #requestReset}): só o limite por IP roda na requisição; todo o resto (busca da conta, limites
 * silenciosos, token e e-mail) roda em segundo plano, depois da resposta. O tempo de resposta e o corpo são os
 * mesmos exista a conta ou não.
 *
 * <p>Confirmação ({@link #confirmReset}): o token é de uso único e só é consumido quando a nova senha é aceita
 * (abrir o link não consome, porque antivírus de e-mail abrem links sozinhos). Os métodos públicos não abrem
 * transação: o bcrypt roda fora dela e só a gravação final usa uma transação curta, como em
 * {@link AccountSettingsService}.
 */
@Slf4j
@Service
public class PasswordResetService {

    public static final Duration TOKEN_TTL = Duration.ofMinutes(30);
    public static final String INVALID_LINK_DETAIL = "Link inválido ou expirado.";
    public static final String REQUEST_RATE_LIMIT_DETAIL = "Muitos pedidos de redefinição de senha. Tente novamente mais tarde.";
    public static final String CONFIRM_RATE_LIMIT_DETAIL = "Muitas tentativas de redefinição de senha. Tente novamente mais tarde.";
    public static final String RESET_PATH = "/redefinir-senha";

    private static final int TOKEN_BYTES = 32;
    private static final int MAX_TOKEN_LENGTH = 128;
    private static final int MAX_IDENTIFIER_LENGTH = 255;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final LoginAttemptRepository loginAttemptRepository;
    private final CredentialChangeAttemptRepository credentialChangeAttemptRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final PasswordResetRateLimitService rateLimitService;
    private final EmailService emailService;
    private final BackgroundDispatcher dispatcher;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final String frontendUrl;

    public PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            LoginAttemptRepository loginAttemptRepository,
            CredentialChangeAttemptRepository credentialChangeAttemptRepository,
            PasswordEncoder passwordEncoder,
            PasswordPolicyValidator passwordPolicyValidator,
            PasswordResetRateLimitService rateLimitService,
            EmailService emailService,
            BackgroundDispatcher dispatcher,
            TransactionTemplate transactionTemplate,
            Clock clock,
            @Value("${chronicles.app.frontend-url:http://localhost:4000}") String frontendUrl) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.loginAttemptRepository = loginAttemptRepository;
        this.credentialChangeAttemptRepository = credentialChangeAttemptRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyValidator = passwordPolicyValidator;
        this.rateLimitService = rateLimitService;
        this.emailService = emailService;
        this.dispatcher = dispatcher;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.frontendUrl = stripTrailingSlashes(frontendUrl);
    }

    /**
     * Registra o pedido e responde de imediato. O limite por IP conta todo pedido, inclusive o inválido (regra 39).
     *
     * @throws RateLimitedActionException se o IP estourou o limite (único caso em que a resposta não é neutra)
     */
    public void requestReset(String identifier, String clientIp) {
        OptionalLong retryAfter = rateLimitService.recordIpRequest(clientIp);
        if (retryAfter.isPresent()) {
            throw new RateLimitedActionException(REQUEST_RATE_LIMIT_DETAIL, retryAfter.getAsLong());
        }

        String normalized = normalizeIdentifier(identifier);
        if (normalized.isEmpty() || normalized.length() > MAX_IDENTIFIER_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe seu e-mail ou nome de usuário.");
        }
        dispatcher.dispatch(() -> processRequestSafely(normalized));
    }

    /**
     * Redefine a senha com o token recebido por e-mail.
     *
     * @throws ResponseStatusException 410 para link inválido, expirado, já usado ou substituído (sem distinguir o
     *                                 motivo); 400 para senha fora da política ou igual à atual
     */
    public void confirmReset(String token, String newPassword, String clientIp) {
        OptionalLong retryAfter = rateLimitService.recordIpConfirm(clientIp);
        if (retryAfter.isPresent()) {
            throw new RateLimitedActionException(CONFIRM_RATE_LIMIT_DETAIL, retryAfter.getAsLong());
        }

        String trimmedToken = token == null ? "" : token.trim();
        if (trimmedToken.isEmpty() || trimmedToken.length() > MAX_TOKEN_LENGTH) {
            throw invalidLink();
        }
        String tokenHash = PasswordResetRateLimitService.sha256Hex(trimmedToken);

        PasswordResetToken stored = tokenRepository.findValidByTokenHash(tokenHash, clock.instant())
                .orElseThrow(PasswordResetService::invalidLink);
        UUID userId = stored.getUserId();
        User user = userRepository.findById(userId)
                .filter(User::isEnabled)
                .orElseThrow(PasswordResetService::invalidLink);

        // Política e "diferente da atual" antes de consumir o token: o usuário pode corrigir e tentar de novo
        passwordPolicyValidator.assertValid(newPassword, user.getEmail(), user.getActualUsername());
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A nova senha deve ser diferente da senha atual.");
        }

        // bcrypt fora da transação: não segura conexão durante o hash
        String newHash = passwordEncoder.encode(newPassword);
        Instant changedAt = clock.instant();

        User updated = inTransaction(() -> {
            User locked = userRepository.findByIdForUpdate(userId)
                    .filter(User::isEnabled)
                    .orElseThrow(PasswordResetService::invalidLink);
            // Atômico: de duas requisições com o mesmo token só uma recebe 1
            if (tokenRepository.consume(tokenHash, clock.instant()) != 1) {
                throw invalidLink();
            }
            locked.setPasswordHash(newHash);
            locked.setPasswordChangedAt(changedAt);
            userRepository.saveAndFlush(locked);

            tokenRepository.deleteAllByUserId(userId);
            // Derruba todas as sessões abertas: quem tinha a senha antiga (ou um token roubado) perde o acesso
            userRepository.incrementTokenVersion(userId);
            clearLockouts(locked);
            return locked;
        });

        log.info("[AccountSecurity] user={} action=PASSWORD_RESET ip={}", userId, clientIp);
        dispatcher.dispatch(() ->
                emailService.sendPasswordChangedNotice(updated.getEmail(), updated.getActualUsername(), changedAt));
    }

    private void processRequestSafely(String normalizedIdentifier) {
        try {
            processRequest(normalizedIdentifier);
        } catch (Exception ex) {
            // Nada aqui pode virar resposta ao usuário (ele já recebeu a neutra): só o tipo da falha vai ao log
            log.error("[PasswordReset] falha ao processar pedido de redefinição: {}", ex.getClass().getSimpleName());
        }
    }

    private void processRequest(String normalizedIdentifier) {
        if (!rateLimitService.tryConsumeIdentifier(normalizedIdentifier)) {
            return;
        }

        User user = userRepository.findByEmail(normalizedIdentifier)
                .or(() -> userRepository.findByUsernameLower(normalizedIdentifier))
                .orElse(null);
        if (user == null || !user.isEnabled()) {
            return;
        }
        if (!rateLimitService.tryConsumeAccount(user.getId())) {
            return;
        }
        if (!rateLimitService.tryConsumeGlobal()) {
            log.warn("[PasswordReset] teto global diário de e-mails atingido: pedido ignorado");
            return;
        }

        String rawToken = newRawToken();
        Instant now = clock.instant();
        UUID userId = user.getId();
        boolean stored = Boolean.TRUE.equals(inTransaction(() -> {
            // Trava a conta para que dois pedidos simultâneos não deixem dois links válidos (só o último vale)
            if (userRepository.findByIdForUpdate(userId).filter(User::isEnabled).isEmpty()) {
                return false;
            }
            tokenRepository.deleteAllByUserId(userId);
            tokenRepository.saveAndFlush(PasswordResetToken.builder()
                    .userId(userId)
                    .tokenHash(PasswordResetRateLimitService.sha256Hex(rawToken))
                    .expiresAt(now.plus(TOKEN_TTL))
                    .createdAt(now)
                    .build());
            return true;
        }));
        if (!stored) {
            return;
        }

        // Fora da transação: não segura conexão do pool durante a conversa com o SMTP
        emailService.sendPasswordResetLink(
                user.getEmail(), user.getActualUsername(), buildLink(rawToken), (int) TOKEN_TTL.toMinutes());
    }

    /** Falhas de login da conta e contador de senha errada da tela de conta: sem isso a pessoa redefine e segue trancada. */
    private void clearLockouts(User user) {
        List<String> identifiers = List.of(
                user.getEmail().trim().toLowerCase(Locale.ROOT),
                user.getActualUsername().trim().toLowerCase(Locale.ROOT));
        loginAttemptRepository.deleteByIdentifierInIgnoreCase(identifiers);
        credentialChangeAttemptRepository
                .findById(new CredentialChangeAttemptId(user.getId(), CredentialChangeAttempt.KIND_PASSWORD_CHECK))
                .ifPresent(credentialChangeAttemptRepository::delete);
    }

    /** O token vai depois do '#': o fragmento não é enviado ao servidor, nem aparece em logs ou no Referer. */
    String buildLink(String rawToken) {
        return frontendUrl + RESET_PATH + "#token=" + rawToken;
    }

    private static String newRawToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String normalizeIdentifier(String identifier) {
        return identifier == null ? "" : identifier.trim().toLowerCase(Locale.ROOT);
    }

    private static String stripTrailingSlashes(String url) {
        String value = StringUtils.hasText(url) ? url.trim() : "";
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static ResponseStatusException invalidLink() {
        return new ResponseStatusException(HttpStatus.GONE, INVALID_LINK_DETAIL);
    }

    private <T> T inTransaction(java.util.function.Supplier<T> work) {
        return transactionTemplate.execute(status -> work.get());
    }
}
