package com.chronicles.controller;

import com.chronicles.domain.LoginAttempt;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.auth.LoginRequest;
import com.chronicles.dto.auth.RegisterRequest;
import com.chronicles.repository.LoginAttemptRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.service.LoginRateLimitService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes da Etapa 6 (rate limit em camadas de login e cadastro, anti-enumeração).
 *
 * <p>Sem {@code @Transactional} (regra 31 do AGENTS.md): cada requisição faz commit de verdade e a limpeza
 * é feita no {@code @AfterEach}. Cada teste usa IPs próprios (via {@code setRemoteAddr}) para não interferir
 * nos contadores dos demais.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "security.rate-limit.login.ip-failure-limit=20",
        "security.rate-limit.login.account-failure-limit=10",
        "security.rate-limit.register.hourly-limit=5",
        "security.rate-limit.register.daily-limit=50"
})
class LoginLayeredRateLimitTest {

    private static final String PASSWORD = "chronicles-pass-2026";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LoginAttemptRepository loginAttemptRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @SpyBean
    private PasswordEncoder passwordEncoder;

    private final List<String> trackedIps = new ArrayList<>();
    private final List<String> trackedIdentifiers = new ArrayList<>();
    private final List<String> trackedEmails = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (String ip : trackedIps) {
            jdbcTemplate.update("DELETE FROM login_attempts WHERE ip_address = ?", ip);
        }
        for (String identifier : trackedIdentifiers) {
            jdbcTemplate.update("DELETE FROM login_attempts WHERE identifier = ?", identifier.toLowerCase(Locale.ROOT));
        }
        for (String email : trackedEmails) {
            userRepository.findByEmail(email).ifPresent(userRepository::delete);
        }
        trackedIps.clear();
        trackedIdentifiers.clear();
        trackedEmails.clear();
    }

    private String uniqueIp() {
        String ip = "10." + (int) (Math.random() * 200 + 1) + "." + (int) (Math.random() * 250 + 1) + "."
                + (int) (Math.random() * 250 + 1);
        trackedIps.add(ip);
        return ip;
    }

    private User createUser(boolean active) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.saveAndFlush(User.builder()
                .username("layer_" + suffix)
                .email("layer_" + suffix + "@chronicles.com")
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .role(Role.ROLE_USER)
                .isActive(active)
                .tokenVersion(0)
                .build());
        trackedEmails.add(user.getEmail());
        trackedIdentifiers.add(user.getEmail());
        trackedIdentifiers.add(user.getActualUsername());
        return user;
    }

    private ResultActions login(String ip, String identifier, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest(identifier, password))));
    }

    private ResultActions register(String ip, String username, String email) throws Exception {
        return mockMvc.perform(post("/api/auth/register")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RegisterRequest(username, email, PASSWORD))));
    }

    @Test
    @DisplayName("1 IP × 20 contas diferentes: a 20ª falha bloqueia o IP e a 21ª recebe 429 com Retry-After")
    void singleIpTestingManyAccountsIsBlockedByIpLayer() throws Exception {
        String ip = uniqueIp();

        for (int i = 1; i <= 19; i++) {
            String id = "stuffing_" + UUID.randomUUID().toString().substring(0, 8) + "@chronicles.com";
            trackedIdentifiers.add(id);
            login(ip, id, "wrong-password").andExpect(status().isUnauthorized());
        }
        String twentieth = "stuffing_" + UUID.randomUUID().toString().substring(0, 8) + "@chronicles.com";
        trackedIdentifiers.add(twentieth);
        login(ip, twentieth, "wrong-password").andExpect(status().isTooManyRequests());

        String twentyFirst = "stuffing_" + UUID.randomUUID().toString().substring(0, 8) + "@chronicles.com";
        trackedIdentifiers.add(twentyFirst);
        login(ip, twentyFirst, "wrong-password")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        LoginAttempt ipRow = loginAttemptRepository.findByIpAddressAndIdentifier(ip, "*").orElseThrow();
        assertThat(ipRow.getAttemptCount()).isEqualTo(20);
        assertThat(ipRow.getBlockedUntil()).isNotNull();
    }

    @Test
    @DisplayName("N IPs × 1 conta: a 10ª falha bloqueia a conta, com teto de 15 minutos no Retry-After")
    void distributedAttackOnOneAccountIsBlockedByAccountLayer() throws Exception {
        User user = createUser(true);

        for (int i = 1; i <= 9; i++) {
            login(uniqueIp(), user.getEmail(), "wrong-password").andExpect(status().isUnauthorized());
        }
        login(uniqueIp(), user.getEmail(), "wrong-password").andExpect(status().isTooManyRequests());

        // Um IP novo e limpo também é barrado, inclusive com a senha correta
        MvcResult blocked = login(uniqueIp(), user.getEmail(), PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andReturn();
        long retryAfter = Long.parseLong(blocked.getResponse().getHeader("Retry-After"));
        assertThat(retryAfter).isBetween(1L, Duration.ofMinutes(15).toSeconds());
    }

    @Test
    @DisplayName("Alternar username e e-mail da mesma conta conta nas duas chaves da camada por conta")
    void alternatingUsernameAndEmailCountsInBothAccountKeys() throws Exception {
        User user = createUser(true);

        for (int i = 0; i < 5; i++) {
            login(uniqueIp(), user.getActualUsername(), "wrong-password").andExpect(status().isUnauthorized());
        }
        for (int i = 0; i < 4; i++) {
            login(uniqueIp(), user.getEmail(), "wrong-password").andExpect(status().isUnauthorized());
        }
        login(uniqueIp(), user.getEmail(), "wrong-password").andExpect(status().isTooManyRequests());

        LoginAttempt emailRow = loginAttemptRepository.findByIpAddressAndIdentifier("*", user.getEmail()).orElseThrow();
        LoginAttempt usernameRow = loginAttemptRepository
                .findByIpAddressAndIdentifier("*", user.getActualUsername().toLowerCase(Locale.ROOT)).orElseThrow();
        assertThat(emailRow.getAttemptCount()).isEqualTo(10);
        assertThat(emailRow.getBlockedUntil()).isNotNull();
        assertThat(usernameRow.getAttemptCount()).isEqualTo(5);
        assertThat(usernameRow.getBlockedUntil()).isNull();
    }

    @Test
    @DisplayName("Usuário inexistente executa a comparação de senha com o hash fictício")
    void unknownUserStillRunsPasswordEncoder() throws Exception {
        String ghost = "ghost_" + UUID.randomUUID().toString().substring(0, 8) + "@chronicles.com";
        trackedIdentifiers.add(ghost);

        login(uniqueIp(), ghost, "probe-password-1").andExpect(status().isUnauthorized());

        verify(passwordEncoder, times(1)).matches(eq("probe-password-1"), anyString());
    }

    @Test
    @DisplayName("Conta inativa responde 401 igual a senha errada, registra a falha e executa o hash fictício")
    void inactiveAccountRespondsLikeWrongPassword() throws Exception {
        User inactive = createUser(false);
        String ip = uniqueIp();

        login(ip, inactive.getEmail(), PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Credenciais Inválidas"));

        verify(passwordEncoder, times(1)).matches(eq(PASSWORD), anyString());
        assertThat(loginAttemptRepository.findByIpAddressAndIdentifier(ip, inactive.getEmail())
                .orElseThrow().getAttemptCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Login inválido (400) conta na camada por IP")
    void invalidLoginRequestCountsTowardIpLayer() throws Exception {
        String ip = uniqueIp();

        login(ip, "a".repeat(256), "whatever").andExpect(status().isBadRequest());

        assertThat(loginAttemptRepository.findByIpAddressAndIdentifier(ip, "*").orElseThrow().getAttemptCount())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("6º cadastro do mesmo IP na hora recebe 429 com Retry-After")
    void sixthRegistrationFromSameIpIsRateLimited() throws Exception {
        String ip = uniqueIp();

        for (int i = 0; i < 5; i++) {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            String email = "reg_" + suffix + "@chronicles.com";
            trackedEmails.add(email);
            register(ip, "reg_" + suffix, email).andExpect(status().isCreated());
        }

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        trackedEmails.add("reg_" + suffix + "@chronicles.com");
        register(ip, "reg_" + suffix, "reg_" + suffix + "@chronicles.com")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        // IP diferente não é afetado
        String other = UUID.randomUUID().toString().substring(0, 8);
        trackedEmails.add("reg_" + other + "@chronicles.com");
        register(uniqueIp(), "reg_" + other, "reg_" + other + "@chronicles.com").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Contador só zera pela last_attempt_at e nunca durante um bloqueio ativo")
    void windowResetsByLastAttemptAndNeverDuringActiveBlock() {
        String resetIp = uniqueIp();
        String blockedIp = uniqueIp();
        String identifier = "window_" + UUID.randomUUID().toString().substring(0, 8);
        trackedIdentifiers.add(identifier);

        Instant now = Instant.now();
        Instant old = now.minus(Duration.ofHours(2));
        Instant windowStart = now.minus(Duration.ofMinutes(15));

        jdbcTemplate.update("""
                INSERT INTO login_attempts (id, ip_address, identifier, attempt_count, blocked_until, first_attempt_at, last_attempt_at)
                VALUES (gen_random_uuid(), ?, ?, 5, NULL, ?, ?)
                """, resetIp, identifier, Timestamp.from(old), Timestamp.from(old));
        jdbcTemplate.update("""
                INSERT INTO login_attempts (id, ip_address, identifier, attempt_count, blocked_until, first_attempt_at, last_attempt_at)
                VALUES (gen_random_uuid(), ?, ?, 5, ?, ?, ?)
                """, blockedIp, identifier, Timestamp.from(now.plus(Duration.ofMinutes(10))),
                Timestamp.from(old), Timestamp.from(old));

        assertThat(loginAttemptRepository.incrementFailure(resetIp, identifier, now, windowStart)).isEqualTo(1);
        assertThat(loginAttemptRepository.incrementFailure(blockedIp, identifier, now, windowStart)).isEqualTo(6);
    }

    @Test
    @DisplayName("Camadas agregadas usam janela fixa: tráfego contínuo não impede o contador de zerar")
    void aggregateWindowResetsByFirstAttemptEvenWithContinuousTraffic() {
        String busyIp = uniqueIp();
        String blockedIp = uniqueIp();

        Instant now = Instant.now();
        Instant windowStart = now.minus(Duration.ofMinutes(15));
        Instant opened = now.minus(Duration.ofMinutes(20));
        Instant recent = now.minus(Duration.ofMinutes(1));

        // IP compartilhado: janela aberta há 20 min, mas com falhas até 1 min atrás (nunca houve pausa de 15 min)
        jdbcTemplate.update("""
                INSERT INTO login_attempts (id, ip_address, identifier, attempt_count, blocked_until, first_attempt_at, last_attempt_at)
                VALUES (gen_random_uuid(), ?, '*', 19, NULL, ?, ?)
                """, busyIp, Timestamp.from(opened), Timestamp.from(recent));
        jdbcTemplate.update("""
                INSERT INTO login_attempts (id, ip_address, identifier, attempt_count, blocked_until, first_attempt_at, last_attempt_at)
                VALUES (gen_random_uuid(), ?, '*', 20, ?, ?, ?)
                """, blockedIp, Timestamp.from(now.plus(Duration.ofMinutes(5))), Timestamp.from(opened), Timestamp.from(recent));

        // A regra antiga (pausa desde a última tentativa) teria somado a 20ª falha e bloqueado o IP
        assertThat(loginAttemptRepository.incrementFailureFixedWindow(busyIp, "*", now, windowStart)).isEqualTo(1);
        // Bloqueio ativo nunca zera o contador
        assertThat(loginAttemptRepository.incrementFailureFixedWindow(blockedIp, "*", now, windowStart)).isEqualTo(21);
    }

    @Test
    @DisplayName("Identificadores digitados não colidem com as chaves internas ('*' e '#register:...')")
    void typedIdentifiersDoNotCollideWithInternalKeys() throws Exception {
        String ip = uniqueIp();
        trackedIdentifiers.add("\\*");
        trackedIdentifiers.add("\\#register:h");

        login(ip, "*", "wrong-password").andExpect(status().isUnauthorized());
        login(ip, "#register:h", "wrong-password").andExpect(status().isUnauthorized());

        // Camada por IP: exatamente uma falha por login (antes, o login "*" somava 2 na mesma linha)
        assertThat(loginAttemptRepository.findByIpAddressAndIdentifier(ip, "*").orElseThrow().getAttemptCount())
                .isEqualTo(2);
        // O contador de cadastro do IP não é tocado
        assertThat(loginAttemptRepository.findByIpAddressAndIdentifier(ip, LoginRateLimitService.REGISTER_HOURLY_KEY))
                .isEmpty();
        // As falhas ficam em chaves escapadas
        assertThat(loginAttemptRepository.findByIpAddressAndIdentifier(ip, "\\*")).isPresent();
        assertThat(loginAttemptRepository.findByIpAddressAndIdentifier(ip, "\\#register:h")).isPresent();
    }

    @Test
    @DisplayName("Aviso de username renomeado pela V18 aparece só no primeiro login")
    void usernameRenamedNoticeIsShownOnlyOnce() throws Exception {
        User user = createUser(true);
        jdbcTemplate.update("UPDATE users SET username_renamed_at = now() WHERE id = ?", user.getId());

        login(uniqueIp(), user.getEmail(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usernameRenamed").value(true));
        login(uniqueIp(), user.getEmail(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usernameRenamed").value(false));
    }

    @Test
    @DisplayName("Login inválido (400) durante bloqueio ativo do IP não incrementa nem estende o bloqueio")
    void invalidLoginRequestDuringIpBlockDoesNotEscalate() throws Exception {
        String ip = uniqueIp();
        Instant now = Instant.now();
        Instant blockedUntil = now.plus(Duration.ofMinutes(10));
        jdbcTemplate.update("""
                INSERT INTO login_attempts (id, ip_address, identifier, attempt_count, blocked_until, first_attempt_at, last_attempt_at)
                VALUES (gen_random_uuid(), ?, '*', 20, ?, ?, ?)
                """, ip, Timestamp.from(blockedUntil), Timestamp.from(now), Timestamp.from(now));

        login(ip, "a".repeat(256), "whatever").andExpect(status().isBadRequest());

        var row = loginAttemptRepository.findByIpAddressAndIdentifier(ip, "*").orElseThrow();
        assertThat(row.getAttemptCount()).isEqualTo(20);
        // O Postgres arredonda para microssegundos: comparar com tolerância (estender o bloqueio somaria 15 min)
        assertThat(row.getBlockedUntil()).isBetween(blockedUntil.minusMillis(1), blockedUntil.plusMillis(1));
    }
}
