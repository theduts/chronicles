package com.chronicles.service;

import com.chronicles.domain.CredentialChangeAttempt;
import com.chronicles.domain.User;
import com.chronicles.dto.account.ChangeEmailRequest;
import com.chronicles.dto.account.ChangePasswordRequest;
import com.chronicles.dto.account.ChangeUsernameRequest;
import com.chronicles.dto.account.RevokeSessionsRequest;
import com.chronicles.dto.auth.AuthResponse;
import com.chronicles.dto.auth.UserSessionResponse;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.repository.PasswordResetTokenRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.chronicles.validation.PasswordPolicyValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Serviço dedicado para alteração de credenciais e revogação de sessões da conta (decisions/info_alteration.md §4.1).
 *
 * <p>Os métodos públicos não abrem transação de propósito: as verificações de rate limit gravam em transações
 * próprias ({@code REQUIRES_NEW} no {@link CredentialChangeRateLimitService}) e a comparação de senha (bcrypt, lenta)
 * roda sem segurar conexão. Só a gravação final usa uma transação curta ({@link #inTransaction}). Assim cada
 * requisição ocupa uma conexão do pool por vez, em vez de uma externa aberta mais uma interna por verificação.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountSettingsService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final JwtService jwtService;
    private final CredentialChangeRateLimitService rateLimitService;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public UserSessionResponse changeUsername(User currentUser, ChangeUsernameRequest request, String clientIp) {
        UUID userId = currentUser.getId();
        String trimmed = request.username().trim();

        rateLimitService.checkAndRecordHourlyAction(userId, CredentialChangeAttempt.KIND_USERNAME_CHANGE);

        UserSessionResponse response = inTransaction(() -> {
            User user = loadUser(userId);
            if (userRepository.existsByUsernameLowerExcludingId(trimmed, userId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Este nome de usuário já está em uso.");
            }
            user.setUsername(trimmed);
            user.setUsernameRenamedAt(null);
            return UserSessionResponse.of(userRepository.saveAndFlush(user));
        });

        log.info("[AccountSecurity] user={} action=USERNAME_CHANGED ip={}", userId, clientIp);
        return response;
    }

    public AuthResponse changeEmail(User currentUser, ChangeEmailRequest request, String clientIp) {
        UUID userId = currentUser.getId();
        User snapshot = loadUser(userId);

        verifyCurrentPassword(userId, snapshot.getPasswordHash(), request.currentPassword());

        // Cota de 5/h independente de 409/400 para impedir enumeração de e-mails por usuários autenticados
        rateLimitService.checkAndRecordHourlyAction(userId, CredentialChangeAttempt.KIND_EMAIL_CHANGE);

        String normalizedNewEmail = request.newEmail().trim().toLowerCase(Locale.ROOT);
        AuthResponse response = inTransaction(() -> {
            User user = loadUser(userId);
            if (normalizedNewEmail.equalsIgnoreCase(user.getEmail())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O novo e-mail deve ser diferente do e-mail atual.");
            }
            if (userRepository.existsByEmailLowerExcludingId(normalizedNewEmail, userId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Este e-mail já está em uso.");
            }
            user.setEmail(normalizedNewEmail);
            userRepository.saveAndFlush(user);
            // Um link de redefinição pedido para o e-mail antigo não pode mais valer
            passwordResetTokenRepository.deleteAllByUserId(userId);
            return issueTokenAfterRevocation(userId);
        });

        log.info("[AccountSecurity] user={} action=EMAIL_CHANGED newEmail={} ip={}",
                userId, maskEmail(normalizedNewEmail), clientIp);
        return response;
    }

    public AuthResponse changePassword(User currentUser, ChangePasswordRequest request, String clientIp) {
        UUID userId = currentUser.getId();
        User snapshot = loadUser(userId);

        verifyCurrentPassword(userId, snapshot.getPasswordHash(), request.currentPassword());

        if (request.newPassword().equals(request.currentPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A nova senha deve ser diferente da senha atual.");
        }
        passwordPolicyValidator.assertValid(request.newPassword(), snapshot.getEmail(), snapshot.getActualUsername());

        // bcrypt fora da transação: não segura conexão durante o hash
        String newHash = passwordEncoder.encode(request.newPassword());
        AuthResponse response = inTransaction(() -> {
            User user = loadUser(userId);
            user.setPasswordHash(newHash);
            user.setPasswordChangedAt(clock.instant());
            userRepository.saveAndFlush(user);
            // A senha mudou por outro caminho: links de redefinição pendentes deixam de valer
            passwordResetTokenRepository.deleteAllByUserId(userId);
            return issueTokenAfterRevocation(userId);
        });

        log.info("[AccountSecurity] user={} action=PASSWORD_CHANGED ip={}", userId, clientIp);
        return response;
    }

    public AuthResponse revokeAllSessions(User currentUser, RevokeSessionsRequest request, String clientIp) {
        UUID userId = currentUser.getId();
        User snapshot = loadUser(userId);

        verifyCurrentPassword(userId, snapshot.getPasswordHash(), request.currentPassword());

        AuthResponse response = inTransaction(() -> issueTokenAfterRevocation(userId));

        log.info("[AccountSecurity] user={} action=SESSIONS_REVOKED ip={}", userId, clientIp);
        return response;
    }

    private void verifyCurrentPassword(UUID userId, String passwordHash, String rawCurrentPassword) {
        rateLimitService.checkPasswordNotBlocked(userId);
        if (!passwordEncoder.matches(rawCurrentPassword, passwordHash)) {
            OptionalLong retryAfter = rateLimitService.recordPasswordFailure(userId);
            if (retryAfter.isPresent()) {
                throw new RateLimitedActionException(
                        CredentialChangeRateLimitService.PASSWORD_BLOCK_DETAIL,
                        retryAfter.getAsLong()
                );
            }
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Senha atual incorreta.");
        }
        rateLimitService.clearPasswordFailures(userId);
    }

    /** Incrementa token_version (revoga todos os tokens anteriores) e emite o token novo com a versão atualizada. */
    private AuthResponse issueTokenAfterRevocation(UUID userId) {
        userRepository.incrementTokenVersion(userId);
        // incrementTokenVersion limpa o contexto de persistência: recarregar para ler a versão nova (regra 33)
        User reloaded = loadUser(userId);
        return AuthResponse.of(jwtService.generateToken(reloaded), reloaded);
    }

    private <T> T inTransaction(java.util.function.Supplier<T> work) {
        return transactionTemplate.execute(status -> work.get());
    }

    private User loadUser(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuário não encontrado."));
    }

    static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "***";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }
}
