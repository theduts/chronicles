package com.chronicles.service;

import com.chronicles.domain.LoginAttempt;
import com.chronicles.exception.LoginRateLimitException;
import com.chronicles.repository.LoginAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Rate limit de login e cadastro em camadas (decisions/info_alteration.md §5.1 e §5.2), todas na tabela
 * {@code login_attempts} com o sentinela {@code '*'} na coluna livre:
 * <ul>
 *   <li><b>(ip, identificador)</b>: força bruta simples, níveis 3/5/10 → 1/5/30 min;</li>
 *   <li><b>(ip, '*')</b>: <i>credential stuffing</i> (1 IP × N contas);</li>
 *   <li><b>('*', identificador)</b>: ataque distribuído (N IPs × 1 conta), com teto curto de bloqueio;</li>
 *   <li><b>(ip, '#register:h' / '#register:d')</b>: cadastros por IP por hora e por dia.</li>
 * </ul>
 *
 * <p>Nenhum método de escrita lança exceção de propósito: lançar dentro da transação desfaria o próprio bloqueio.
 * Quem chama lança o 429 depois que o método retornar (e commitar).
 */
@Service
@RequiredArgsConstructor
public class LoginRateLimitService {

    public static final String ANY = "*";
    public static final String REGISTER_HOURLY_KEY = "#register:h";
    public static final String REGISTER_DAILY_KEY = "#register:d";

    public static final int TIER_1_ATTEMPTS = 3;
    public static final Duration TIER_1_DURATION = Duration.ofMinutes(1);

    public static final int TIER_2_ATTEMPTS = 5;
    public static final Duration TIER_2_DURATION = Duration.ofMinutes(5);

    public static final int TIER_3_ATTEMPTS = 10;
    public static final Duration TIER_3_DURATION = Duration.ofMinutes(30);

    /** Janela de contagem da camada (ip, identificador). */
    public static final Duration PRIMARY_WINDOW = Duration.ofHours(24);

    /** Janela de contagem das camadas agregadas (por IP e por conta). */
    public static final Duration AGGREGATE_WINDOW = Duration.ofMinutes(15);

    public static final Duration IP_BLOCK_DURATION = Duration.ofMinutes(15);

    public static final Duration ACCOUNT_BLOCK_DURATION = Duration.ofMinutes(5);
    /** Teto do bloqueio por conta: bloqueio longo permitiria trancar a vítima fora da própria conta. */
    public static final Duration ACCOUNT_BLOCK_CAP = Duration.ofMinutes(15);

    public static final Duration REGISTER_HOURLY_WINDOW = Duration.ofHours(1);
    public static final Duration REGISTER_DAILY_WINDOW = Duration.ofDays(1);

    public static final String REGISTER_BLOCK_DETAIL = "Muitas tentativas de cadastro. Tente novamente mais tarde.";

    private final LoginAttemptRepository loginAttemptRepository;
    private final Clock clock;

    @Value("${security.rate-limit.login.ip-failure-limit:20}")
    private int ipFailureLimit = 20;

    @Value("${security.rate-limit.login.account-failure-limit:10}")
    private int accountFailureLimit = 10;

    @Value("${security.rate-limit.register.hourly-limit:5}")
    private int registerHourlyLimit = 5;

    @Value("${security.rate-limit.register.daily-limit:20}")
    private int registerDailyLimit = 20;

    /**
     * Roda antes de qualquer busca por usuário (regra 14 do AGENTS.md) e nunca escreve: requisições recebidas
     * durante um bloqueio ativo não incrementam contadores (anti-escalação).
     */
    @Transactional(readOnly = true)
    public void checkNotBlocked(String ipAddress, String identifier) {
        String normIdentifier = normalizeIdentifier(identifier);
        Instant now = clock.instant();
        long remainingSeconds = 0L;
        for (String[] key : List.<String[]>of(
                new String[]{ipAddress, normIdentifier},
                new String[]{ipAddress, ANY},
                new String[]{ANY, normIdentifier})) {
            remainingSeconds = Math.max(remainingSeconds, remainingBlockSeconds(key[0], key[1], now));
        }
        if (remainingSeconds > 0) {
            throw new LoginRateLimitException(remainingSeconds);
        }
    }

    @Transactional
    public OptionalLong recordFailure(String ipAddress, String identifier) {
        return recordFailure(ipAddress, identifier, null);
    }

    /**
     * Registra uma falha de login nas três camadas e devolve os segundos do maior bloqueio atingido, se algum.
     *
     * @param canonicalEmail e-mail da conta, quando o usuário existe: a camada por conta também conta nele, para
     *                       que alternar entre username e e-mail não dobre as tentativas indefinidamente.
     */
    @Transactional
    public OptionalLong recordFailure(String ipAddress, String identifier, String canonicalEmail) {
        String normIdentifier = normalizeIdentifier(identifier);
        Instant now = clock.instant();

        long blockSeconds = hitProgressive(ipAddress, normIdentifier, now, PRIMARY_WINDOW, this::primaryBlockUntil);
        blockSeconds = Math.max(blockSeconds, hitAggregate(ipAddress, ANY, now, AGGREGATE_WINDOW, this::ipBlockUntil));
        blockSeconds = Math.max(blockSeconds, hitAggregate(ANY, normIdentifier, now, AGGREGATE_WINDOW, this::accountBlockUntil));

        if (canonicalEmail != null) {
            String normEmail = normalizeIdentifier(canonicalEmail);
            if (!normEmail.equals(normIdentifier)) {
                blockSeconds = Math.max(blockSeconds, hitAggregate(ANY, normEmail, now, AGGREGATE_WINDOW, this::accountBlockUntil));
            }
        }
        return blockSeconds > 0 ? OptionalLong.of(blockSeconds) : OptionalLong.empty();
    }

    /**
     * Requisição de login inválida (400) conta na camada por IP (regra 39 do AGENTS.md). Durante um bloqueio
     * ativo do IP não incrementa nada (anti-escalação, regra 14): senão cada requisição inválida estenderia
     * o bloqueio indefinidamente.
     */
    @Transactional
    public void recordInvalidRequest(String ipAddress) {
        Instant now = clock.instant();
        if (remainingBlockSeconds(ipAddress, ANY, now) > 0) {
            return;
        }
        hitAggregate(ipAddress, ANY, now, AGGREGATE_WINDOW, this::ipBlockUntil);
    }

    /**
     * Limpa apenas (ip, identificador) e ('*', identificador). O contador por IP continua contando, para não ser
     * "resetado" por um login legítimo do atacante numa conta própria.
     */
    @Transactional
    public void recordSuccess(String ipAddress, String identifier) {
        String normIdentifier = normalizeIdentifier(identifier);
        loginAttemptRepository.findByIpAddressAndIdentifier(ipAddress, normIdentifier)
                .ifPresent(loginAttemptRepository::delete);
        loginAttemptRepository.findByIpAddressAndIdentifier(ANY, normIdentifier)
                .ifPresent(loginAttemptRepository::delete);
    }

    /**
     * Conta toda tentativa de cadastro do IP (limites por hora e por dia) e devolve os segundos de espera quando
     * o limite estoura. Tentativa recusada também consome o contador (regra 39).
     */
    @Transactional
    public OptionalLong recordRegistrationAttempt(String ipAddress) {
        Instant now = clock.instant();
        OptionalLong hourly = registerLayer(ipAddress, REGISTER_HOURLY_KEY, registerHourlyLimit, REGISTER_HOURLY_WINDOW, now);
        if (hourly.isPresent()) {
            return hourly;
        }
        return registerLayer(ipAddress, REGISTER_DAILY_KEY, registerDailyLimit, REGISTER_DAILY_WINDOW, now);
    }

    private OptionalLong registerLayer(String ipAddress, String key, int limit, Duration window, Instant now) {
        Optional<LoginAttempt> existing = loginAttemptRepository.findByIpAddressAndIdentifier(ipAddress, key);
        if (existing.isPresent() && existing.get().getBlockedUntil() != null
                && existing.get().getBlockedUntil().isAfter(now)) {
            return OptionalLong.of(ceilSeconds(now, existing.get().getBlockedUntil()));
        }
        int count = loginAttemptRepository.incrementFailureFixedWindow(ipAddress, key, now, now.minus(window));
        if (count > limit) {
            Instant until = now.plus(window);
            loginAttemptRepository.extendBlock(ipAddress, key, until);
            return OptionalLong.of(ceilSeconds(now, until));
        }
        return OptionalLong.empty();
    }

    /**
     * Camada (ip, identificador), com níveis progressivos: só zera depois de uma pausa sem tentativas do tamanho
     * da janela, para não derrubar os níveis 2 e 3 de quem ataca devagar e sem parar.
     */
    private long hitProgressive(String ipAddress, String identifier, Instant now, Duration window,
                                java.util.function.BiFunction<Integer, Instant, Instant> blockFunction) {
        int newCount = loginAttemptRepository.incrementFailure(ipAddress, identifier, now, now.minus(window));
        return applyBlock(ipAddress, identifier, now, newCount, blockFunction);
    }

    /** Camadas agregadas ("N falhas em X minutos"): janela fixa aberta pela primeira tentativa. */
    private long hitAggregate(String ipAddress, String identifier, Instant now, Duration window,
                              java.util.function.BiFunction<Integer, Instant, Instant> blockFunction) {
        int newCount = loginAttemptRepository.incrementFailureFixedWindow(ipAddress, identifier, now, now.minus(window));
        return applyBlock(ipAddress, identifier, now, newCount, blockFunction);
    }

    private long applyBlock(String ipAddress, String identifier, Instant now, int newCount,
                            java.util.function.BiFunction<Integer, Instant, Instant> blockFunction) {
        Instant blockUntil = blockFunction.apply(newCount, now);
        if (blockUntil == null) {
            return 0L;
        }
        loginAttemptRepository.extendBlock(ipAddress, identifier, blockUntil);
        return Math.max(1L, Duration.between(now, blockUntil).toSeconds());
    }

    private long remainingBlockSeconds(String ipAddress, String identifier, Instant now) {
        return loginAttemptRepository.findByIpAddressAndIdentifier(ipAddress, identifier)
                .map(LoginAttempt::getBlockedUntil)
                .filter(blockedUntil -> blockedUntil != null && blockedUntil.isAfter(now))
                .map(blockedUntil -> ceilSeconds(now, blockedUntil))
                .orElse(0L);
    }

    private Instant primaryBlockUntil(int attemptCount, Instant now) {
        if (attemptCount >= TIER_3_ATTEMPTS) {
            return now.plus(TIER_3_DURATION);
        } else if (attemptCount >= TIER_2_ATTEMPTS) {
            return now.plus(TIER_2_DURATION);
        } else if (attemptCount >= TIER_1_ATTEMPTS) {
            return now.plus(TIER_1_DURATION);
        }
        return null;
    }

    private Instant ipBlockUntil(int attemptCount, Instant now) {
        return attemptCount >= ipFailureLimit ? now.plus(IP_BLOCK_DURATION) : null;
    }

    private Instant accountBlockUntil(int attemptCount, Instant now) {
        if (attemptCount >= accountFailureLimit * 2) {
            return now.plus(ACCOUNT_BLOCK_CAP);
        } else if (attemptCount >= accountFailureLimit) {
            return now.plus(ACCOUNT_BLOCK_DURATION);
        }
        return null;
    }

    private static long ceilSeconds(Instant now, Instant until) {
        return Math.max(1L, (long) Math.ceil((until.toEpochMilli() - now.toEpochMilli()) / 1000.0));
    }

    /**
     * Normaliza o identificador digitado e o separa do espaço das chaves internas ({@link #ANY} e as chaves de
     * cadastro, que começam com '#'). Sem o escape, um login com identificador "*" ou "#register:h" cairia nas
     * linhas da camada por IP ou do limite de cadastro. O escape é injetivo: prefixa '\' em todo identificador
     * que comece com '*', '#' ou '\', então dois identificadores diferentes nunca viram a mesma chave.
     */
    static String normalizeIdentifier(String identifier) {
        if (identifier == null) {
            return "";
        }
        String normalized = identifier.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith(ANY) || normalized.startsWith("#") || normalized.startsWith("\\")) {
            return "\\" + normalized;
        }
        return normalized;
    }
}
