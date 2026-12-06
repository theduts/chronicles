package com.chronicles.service;

import com.chronicles.repository.LoginAttemptRepository;
import com.chronicles.domain.LoginAttempt;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Limites do fluxo de recuperação de senha (decisions/recuperacao_senha.md), gravados em {@code login_attempts}
 * com chaves sentinela que começam com '#', fora do espaço dos identificadores de login (que escapam o '#'):
 * <ul>
 *   <li><b>por IP, pedido</b> e <b>por IP, envio da nova senha</b>: respondem 429;</li>
 *   <li><b>por identificador digitado</b> e <b>por conta</b>: <i>silenciosos</i>. Estourado o limite, o pedido
 *       continua recebendo a resposta neutra, só não gera e-mail. Um 429 aqui revelaria quais contas existem;</li>
 *   <li><b>global por dia</b>: teto de e-mails abaixo do limite diário do Gmail, também silencioso.</li>
 * </ul>
 *
 * <p>Cada método grava em transação própria ({@code REQUIRES_NEW}) e nunca lança: o 429 é lançado por quem
 * chama, depois do commit (regras 14, 31 e 39 do AGENTS.md). Pedidos recusados também consomem o contador, e
 * enquanto há bloqueio ativo nada é incrementado (anti-escalação).
 */
@Service
@RequiredArgsConstructor
public class PasswordResetRateLimitService {

    public static final String IP_REQUEST_KEY = "#pwreset:req";
    public static final String IP_CONFIRM_KEY = "#pwreset:cfm";
    public static final String IDENTIFIER_SCOPE = "#pwreset:id";
    public static final String ACCOUNT_SCOPE = "#pwreset:acct";
    public static final String GLOBAL_SCOPE = "#pwreset:global";
    public static final String GLOBAL_KEY = "#day";

    public static final Duration HOURLY_WINDOW = Duration.ofHours(1);
    public static final Duration DAILY_WINDOW = Duration.ofDays(1);

    private final LoginAttemptRepository loginAttemptRepository;
    private final Clock clock;

    @Value("${chronicles.password-reset.ip-request-limit-per-hour:20}")
    private int ipRequestLimit = 20;

    @Value("${chronicles.password-reset.ip-confirm-limit-per-hour:20}")
    private int ipConfirmLimit = 20;

    @Value("${chronicles.password-reset.account-request-limit-per-hour:5}")
    private int accountRequestLimit = 5;

    @Value("${chronicles.password-reset.global-daily-limit:300}")
    private int globalDailyLimit = 300;

    /** Pedido de redefinição do IP. Presente = estourou o limite (segundos de espera). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OptionalLong recordIpRequest(String ipAddress) {
        return hit(ipAddress, IP_REQUEST_KEY, ipRequestLimit, HOURLY_WINDOW);
    }

    /** Envio da nova senha pelo IP. Presente = estourou o limite (segundos de espera). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OptionalLong recordIpConfirm(String ipAddress) {
        return hit(ipAddress, IP_CONFIRM_KEY, ipConfirmLimit, HOURLY_WINDOW);
    }

    /** Conta o identificador digitado (e-mail ou usuário), exista a conta ou não. {@code true} = pode seguir. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryConsumeIdentifier(String normalizedIdentifier) {
        return hit(IDENTIFIER_SCOPE, sha256Hex(normalizedIdentifier), accountRequestLimit, HOURLY_WINDOW).isEmpty();
    }

    /** Conta a conta resolvida, para quem alterna entre e-mail e usuário não ganhar o dobro. {@code true} = pode seguir. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryConsumeAccount(UUID userId) {
        return hit(ACCOUNT_SCOPE, userId.toString(), accountRequestLimit, HOURLY_WINDOW).isEmpty();
    }

    /** Teto global de e-mails por dia. {@code true} = pode enviar. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryConsumeGlobal() {
        return hit(GLOBAL_SCOPE, GLOBAL_KEY, globalDailyLimit, DAILY_WINDOW).isEmpty();
    }

    private OptionalLong hit(String scope, String key, int limit, Duration window) {
        Instant now = clock.instant();
        Optional<LoginAttempt> existing = loginAttemptRepository.findByIpAddressAndIdentifier(scope, key);
        if (existing.isPresent() && existing.get().getBlockedUntil() != null
                && existing.get().getBlockedUntil().isAfter(now)) {
            return OptionalLong.of(ceilSeconds(now, existing.get().getBlockedUntil()));
        }
        int count = loginAttemptRepository.incrementFailureFixedWindow(scope, key, now, now.minus(window));
        if (count > limit) {
            Instant until = now.plus(window);
            loginAttemptRepository.extendBlock(scope, key, until);
            return OptionalLong.of(ceilSeconds(now, until));
        }
        return OptionalLong.empty();
    }

    private static long ceilSeconds(Instant now, Instant until) {
        return Math.max(1L, (long) Math.ceil((until.toEpochMilli() - now.toEpochMilli()) / 1000.0));
    }

    /** O identificador digitado vira hash: a tabela não guarda e-mails de quem pediu redefinição. */
    static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 indisponível", ex);
        }
    }
}
