package com.chronicles.controller;

import com.chronicles.domain.CredentialChangeAttempt;
import com.chronicles.domain.PasswordResetToken;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.mail.EmailService;
import com.chronicles.repository.CredentialChangeAttemptRepository;
import com.chronicles.repository.PasswordResetTokenRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.chronicles.service.PasswordResetRateLimitService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Fluxo completo de recuperação de senha (decisions/recuperacao_senha.md). Sem {@code @Transactional} de propósito:
 * cada requisição precisa fazer commit de verdade (regras 31 e 53 do AGENTS.md). O envio roda na própria thread
 * ({@code chronicles.mail.async=false}) e o {@link EmailService} é simulado para capturar o link.
 *
 * <p>Cada teste usa um IP próprio (os limites por IP vivem no banco e atravessariam os testes) e a limpeza apaga só
 * o que o teste criou.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PasswordResetFlowTest {

    private static final String OLD_PASSWORD = "Velha-senha-77";
    private static final String NEW_PASSWORD = "Nova-senha-do-Chronicles-91";
    private static final String LINK_PREFIX = "http://localhost:4000/redefinir-senha#token=";
    private static final String NEUTRAL_MESSAGE =
            "Se existir uma conta com esses dados, enviamos um link de redefinição para o e-mail cadastrado.";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordResetTokenRepository tokenRepository;
    @Autowired private CredentialChangeAttemptRepository credentialChangeAttemptRepository;
    @Autowired private PasswordResetRateLimitService rateLimitService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockBean private EmailService emailService;

    private final List<UUID> createdUserIds = new ArrayList<>();
    private final List<String> usedIps = new ArrayList<>();
    private final List<String> usedIdentifierHashes = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (UUID id : createdUserIds) {
            jdbcTemplate.update("DELETE FROM login_attempts WHERE ip_address = ? AND identifier = ?",
                    PasswordResetRateLimitService.ACCOUNT_SCOPE, id.toString());
            jdbcTemplate.update("DELETE FROM credential_change_attempts WHERE user_id = ?", id);
            userRepository.deleteById(id);
        }
        for (String ip : usedIps) {
            jdbcTemplate.update("DELETE FROM login_attempts WHERE ip_address = ?", ip);
        }
        for (String hash : usedIdentifierHashes) {
            jdbcTemplate.update("DELETE FROM login_attempts WHERE ip_address = ? AND identifier = ?",
                    PasswordResetRateLimitService.IDENTIFIER_SCOPE, hash);
        }
        jdbcTemplate.update("DELETE FROM login_attempts WHERE ip_address = ?", PasswordResetRateLimitService.GLOBAL_SCOPE);
        createdUserIds.clear();
        usedIps.clear();
        usedIdentifierHashes.clear();
    }

    // ---------------------------------------------------------------- pedido

    @Test
    @DisplayName("Pedido por e-mail: 202 neutro, token só como hash e link com o token no fragmento")
    void requestByEmailSendsLinkWithTokenInFragment() throws Exception {
        User user = createUser(true);
        String ip = newIp();

        postForgot(user.getEmail(), ip)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(NEUTRAL_MESSAGE));

        String link = captureSingleLink(user);
        assertThat(link).startsWith(LINK_PREFIX);
        String rawToken = link.substring(LINK_PREFIX.length());

        List<PasswordResetToken> tokens = tokensOf(user);
        assertThat(tokens).hasSize(1);
        assertThat(tokens.get(0).getTokenHash()).isEqualTo(sha256Hex(rawToken)).isNotEqualTo(rawToken);
        assertThat(tokens.get(0).getExpiresAt()).isAfter(Instant.now().plus(Duration.ofMinutes(29)));
        assertThat(tokens.get(0).getExpiresAt()).isBefore(Instant.now().plus(Duration.ofMinutes(31)));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM password_reset_tokens WHERE token_hash = ?", Integer.class, rawToken)).isZero();
    }

    @Test
    @DisplayName("Pedido pelo nome de usuário (sem diferenciar maiúsculas) envia para o e-mail cadastrado")
    void requestByUsernameSendsToRegisteredEmail() throws Exception {
        User user = createUser(true);

        postForgot("  " + user.getActualUsername().toUpperCase() + "  ", newIp())
                .andExpect(status().isAccepted());

        verify(emailService).sendPasswordResetLink(eq(user.getEmail()), eq(user.getActualUsername()), anyString(), eq(30));
    }

    @Test
    @DisplayName("Conta inexistente e conta inativa respondem igual à existente e não enviam nada")
    void unknownAndInactiveAccountsGetTheSameResponseAndNoEmail() throws Exception {
        User inactive = createUser(false);
        String unknown = "ninguem_" + UUID.randomUUID() + "@chronicles.com";
        usedIdentifierHashes.add(sha256Hex(unknown));
        usedIdentifierHashes.add(sha256Hex(inactive.getEmail()));

        String unknownBody = postForgot(unknown, newIp()).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        String inactiveBody = postForgot(inactive.getEmail(), newIp()).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();

        assertThat(unknownBody).isEqualTo(inactiveBody).contains(NEUTRAL_MESSAGE);
        verifyNoInteractions(emailService);
        assertThat(tokensOf(inactive)).isEmpty();
    }

    @Test
    @DisplayName("Identificador vazio ou enorme: 400")
    void blankOrHugeIdentifierIsRejected() throws Exception {
        postForgot("   ", newIp()).andExpect(status().isBadRequest());
        postForgot("a".repeat(300), newIp()).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON).content("{}")
                        .with(remoteAddr(newIp())))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(emailService);
    }

    @Test
    @DisplayName("Limite por IP: o 21º pedido na hora responde 429, mesmo com pedidos inválidos contando")
    void ipLimitAnswers429AndCountsInvalidRequests() throws Exception {
        String ip = newIp();
        for (int i = 0; i < 10; i++) {
            postForgot("ninguem_" + i + "_" + UUID.randomUUID() + "@chronicles.com", ip).andExpect(status().isAccepted());
        }
        for (int i = 0; i < 10; i++) {
            postForgot("   ", ip).andExpect(status().isBadRequest());
        }

        postForgot("qualquer@chronicles.com", ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(result -> assertThat(result.getResponse().getHeader("Retry-After")).isNotBlank());
    }

    @Test
    @DisplayName("Limite por conta é silencioso: o 6º pedido na hora recebe 202 e não gera e-mail")
    void accountLimitIsSilent() throws Exception {
        User user = createUser(true);
        usedIdentifierHashes.add(sha256Hex(user.getEmail()));
        String ip = newIp();

        for (int i = 0; i < 5; i++) {
            postForgot(user.getEmail(), ip).andExpect(status().isAccepted());
        }
        verify(emailService, times(5)).sendPasswordResetLink(eq(user.getEmail()), anyString(), anyString(), anyInt());

        String sixthBody = postForgot(user.getEmail(), ip).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        assertThat(sixthBody).contains(NEUTRAL_MESSAGE);
        verify(emailService, times(5)).sendPasswordResetLink(eq(user.getEmail()), anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("Alternar entre e-mail e nome de usuário não dobra o limite da conta")
    void alternatingIdentifiersDoesNotDoubleTheAccountLimit() throws Exception {
        User user = createUser(true);
        usedIdentifierHashes.add(sha256Hex(user.getEmail()));
        usedIdentifierHashes.add(sha256Hex(user.getActualUsername().toLowerCase()));
        String ip = newIp();

        for (int i = 0; i < 5; i++) {
            postForgot(i % 2 == 0 ? user.getEmail() : user.getActualUsername(), ip).andExpect(status().isAccepted());
        }
        postForgot(user.getActualUsername(), ip).andExpect(status().isAccepted());
        postForgot(user.getEmail(), ip).andExpect(status().isAccepted());

        verify(emailService, times(5)).sendPasswordResetLink(eq(user.getEmail()), anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("Teto global diário: estourado, o pedido continua neutro e não envia")
    void globalDailyCapSilentlyStopsSending() throws Exception {
        User first = createUser(true);
        User second = createUser(true);
        ReflectionTestUtils.setField(rateLimitService, "globalDailyLimit", 1);
        try {
            postForgot(first.getEmail(), newIp()).andExpect(status().isAccepted());
            postForgot(second.getEmail(), newIp()).andExpect(status().isAccepted());
        } finally {
            ReflectionTestUtils.setField(rateLimitService, "globalDailyLimit", 300);
        }

        verify(emailService, times(1)).sendPasswordResetLink(anyString(), anyString(), anyString(), anyInt());
        assertThat(tokensOf(second)).isEmpty();
    }

    @Test
    @DisplayName("Falha do envio de e-mail não vaza para a resposta")
    void emailFailureDoesNotLeakToTheResponse() throws Exception {
        User user = createUser(true);
        org.mockito.Mockito.doThrow(new IllegalStateException("smtp fora do ar"))
                .when(emailService).sendPasswordResetLink(anyString(), anyString(), anyString(), anyInt());

        postForgot(user.getEmail(), newIp())
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(NEUTRAL_MESSAGE));
    }

    @Test
    @DisplayName("Novo pedido invalida o link anterior: só o último vale")
    void newRequestInvalidatesThePreviousLink() throws Exception {
        User user = createUser(true);
        usedIdentifierHashes.add(sha256Hex(user.getEmail()));
        String ip = newIp();

        postForgot(user.getEmail(), ip).andExpect(status().isAccepted());
        postForgot(user.getEmail(), ip).andExpect(status().isAccepted());
        List<String> links = captureLinks(user, 2);
        String firstToken = tokenOf(links.get(0));
        String secondToken = tokenOf(links.get(1));

        assertThat(tokensOf(user)).hasSize(1);
        postReset(firstToken, NEW_PASSWORD, ip).andExpect(status().isGone());
        postReset(secondToken, NEW_PASSWORD, ip).andExpect(status().isNoContent());
    }

    // ---------------------------------------------------------------- confirmação

    @Test
    @DisplayName("Reset: troca a senha, derruba sessões, limpa bloqueios e avisa por e-mail")
    void resetChangesPasswordRevokesSessionsAndClearsLockouts() throws Exception {
        User user = createUser(true);
        String ip = newIp();
        String oldJwt = jwtService.generateToken(userRepository.findById(user.getId()).orElseThrow());
        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + oldJwt)).andExpect(status().isOk());

        insertLoginLockout(user.getEmail());
        insertLoginLockout(user.getActualUsername().toLowerCase());
        jdbcTemplate.update(
                "INSERT INTO credential_change_attempts (user_id, kind, attempt_count, blocked_until) VALUES (?, ?, 5, now() + interval '30 minutes')",
                user.getId(), CredentialChangeAttempt.KIND_PASSWORD_CHECK);

        postForgot(user.getEmail(), ip).andExpect(status().isAccepted());
        String token = tokenOf(captureSingleLink(user));
        int tokenVersionBefore = userRepository.findById(user.getId()).orElseThrow().getTokenVersion();

        postReset(token, NEW_PASSWORD, ip).andExpect(status().isNoContent());

        User reloaded = userRepository.findById(user.getId()).orElseThrow();
        assertThat(passwordEncoder.matches(NEW_PASSWORD, reloaded.getPasswordHash())).isTrue();
        assertThat(passwordEncoder.matches(OLD_PASSWORD, reloaded.getPasswordHash())).isFalse();
        assertThat(reloaded.getPasswordChangedAt()).isNotNull();
        assertThat(reloaded.getTokenVersion()).isEqualTo(tokenVersionBefore + 1);
        assertThat(tokensOf(user)).isEmpty();

        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + oldJwt)).andExpect(status().isForbidden());
        assertThat(loginLockoutCount(user)).isZero();
        assertThat(credentialChangeAttemptRepository.findById(
                new com.chronicles.domain.CredentialChangeAttemptId(user.getId(), CredentialChangeAttempt.KIND_PASSWORD_CHECK))).isEmpty();
        verify(emailService).sendPasswordChangedNotice(eq(user.getEmail()), eq(user.getActualUsername()), any(Instant.class));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + user.getEmail() + "\",\"password\":\"" + NEW_PASSWORD + "\"}")
                        .with(remoteAddr(ip)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Token usado uma vez não funciona de novo")
    void tokenIsSingleUse() throws Exception {
        User user = createUser(true);
        String ip = newIp();
        postForgot(user.getEmail(), ip).andExpect(status().isAccepted());
        String token = tokenOf(captureSingleLink(user));

        postReset(token, NEW_PASSWORD, ip).andExpect(status().isNoContent());
        postReset(token, "Outra-senha-forte-55", ip).andExpect(status().isGone());
    }

    @Test
    @DisplayName("Token inexistente, vazio, gigante e expirado respondem 410 com a mesma mensagem")
    void invalidAndExpiredTokensAreGenericGone() throws Exception {
        User user = createUser(true);
        String ip = newIp();
        String expiredRaw = "expirado-" + UUID.randomUUID();
        tokenRepository.saveAndFlush(PasswordResetToken.builder()
                .userId(user.getId())
                .tokenHash(sha256Hex(expiredRaw))
                .expiresAt(Instant.now().minusSeconds(60))
                .createdAt(Instant.now().minus(Duration.ofMinutes(31)))
                .build());

        String detailA = postReset("nunca-existiu", NEW_PASSWORD, ip).andExpect(status().isGone())
                .andReturn().getResponse().getContentAsString();
        String detailB = postReset(expiredRaw, NEW_PASSWORD, ip).andExpect(status().isGone())
                .andReturn().getResponse().getContentAsString();
        postReset("", NEW_PASSWORD, ip).andExpect(status().isGone());
        postReset("x".repeat(500), NEW_PASSWORD, ip).andExpect(status().isGone());
        mockMvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON).content("{}")
                .with(remoteAddr(ip))).andExpect(status().isGone());

        assertThat(detailA).contains("Link inválido ou expirado.");
        assertThat(detailB).contains("Link inválido ou expirado.");
        assertThat(passwordEncoder.matches(OLD_PASSWORD, userRepository.findById(user.getId()).orElseThrow().getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("Senha fora da política ou igual à atual: 400 sem consumir o token")
    void rejectedPasswordKeepsTheTokenUsable() throws Exception {
        User user = createUser(true);
        String ip = newIp();
        postForgot(user.getEmail(), ip).andExpect(status().isAccepted());
        String token = tokenOf(captureSingleLink(user));

        postReset(token, "curta", ip).andExpect(status().isBadRequest());
        postReset(token, "12345678", ip).andExpect(status().isBadRequest());
        postReset(token, OLD_PASSWORD, ip).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("A nova senha deve ser diferente da senha atual."));
        postReset(token, null, ip).andExpect(status().isBadRequest());
        assertThat(tokensOf(user)).hasSize(1);

        postReset(token, NEW_PASSWORD, ip).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("Conta desativada depois do pedido: o link deixa de funcionar")
    void deactivatedAccountCannotReset() throws Exception {
        User user = createUser(true);
        String ip = newIp();
        postForgot(user.getEmail(), ip).andExpect(status().isAccepted());
        String token = tokenOf(captureSingleLink(user));
        jdbcTemplate.update("UPDATE users SET is_active = FALSE WHERE id = ?", user.getId());

        postReset(token, NEW_PASSWORD, ip).andExpect(status().isGone());
        assertThat(passwordEncoder.matches(OLD_PASSWORD, userRepository.findById(user.getId()).orElseThrow().getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("Limite por IP no envio da nova senha: 21ª tentativa na hora responde 429")
    void confirmIpLimitAnswers429() throws Exception {
        String ip = newIp();
        for (int i = 0; i < 20; i++) {
            postReset("palpite-" + i, NEW_PASSWORD, ip).andExpect(status().isGone());
        }
        postReset("palpite-final", NEW_PASSWORD, ip).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("Duas confirmações simultâneas com o mesmo token: só uma vence")
    void concurrentConfirmationsWithSameTokenOnlyOneWins() throws Exception {
        User user = createUser(true);
        String ip = newIp();
        postForgot(user.getEmail(), ip).andExpect(status().isAccepted());
        String token = tokenOf(captureSingleLink(user));

        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger noContent = new AtomicInteger();
        AtomicInteger gone = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                String password = NEW_PASSWORD + "-" + i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    int code = postReset(token, password, ip).andReturn().getResponse().getStatus();
                    if (code == 204) {
                        noContent.incrementAndGet();
                    } else if (code == 410) {
                        gone.incrementAndGet();
                    }
                    return null;
                }));
            }
            ready.await(10, TimeUnit.SECONDS);
            go.countDown();
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(noContent.get()).isEqualTo(1);
        assertThat(gone.get()).isEqualTo(threads - 1);
        verify(emailService, times(1)).sendPasswordChangedNotice(anyString(), anyString(), any(Instant.class));
    }

    // ---------------------------------------------------------------- invalidação por outros caminhos

    @Test
    @DisplayName("Trocar a senha pela tela de conta invalida os links pendentes")
    void changingPasswordFromAccountSettingsInvalidatesPendingLinks() throws Exception {
        User user = createUser(true);
        String ip = newIp();
        postForgot(user.getEmail(), ip).andExpect(status().isAccepted());
        String token = tokenOf(captureSingleLink(user));
        String jwt = jwtService.generateToken(userRepository.findById(user.getId()).orElseThrow());

        mockMvc.perform(patch("/api/users/me/password").header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + OLD_PASSWORD + "\",\"newPassword\":\"Senha-pela-conta-42\"}")
                        .with(remoteAddr(ip)))
                .andExpect(status().isOk());

        assertThat(tokensOf(user)).isEmpty();
        postReset(token, NEW_PASSWORD, ip).andExpect(status().isGone());
    }

    @Test
    @DisplayName("Trocar o e-mail da conta invalida os links pendentes")
    void changingEmailInvalidatesPendingLinks() throws Exception {
        User user = createUser(true);
        String ip = newIp();
        postForgot(user.getEmail(), ip).andExpect(status().isAccepted());
        String token = tokenOf(captureSingleLink(user));
        String jwt = jwtService.generateToken(userRepository.findById(user.getId()).orElseThrow());

        mockMvc.perform(patch("/api/users/me/email").header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + OLD_PASSWORD + "\",\"newEmail\":\"novo_" + UUID.randomUUID() + "@chronicles.com\"}")
                        .with(remoteAddr(ip)))
                .andExpect(status().isOk());

        assertThat(tokensOf(user)).isEmpty();
        postReset(token, NEW_PASSWORD, ip).andExpect(status().isGone());
        verify(emailService, never()).sendPasswordChangedNotice(anyString(), anyString(), any(Instant.class));
    }

    // ---------------------------------------------------------------- apoio

    private org.springframework.test.web.servlet.ResultActions postForgot(String identifier, String ip) throws Exception {
        String body = "{\"identifier\":\"" + identifier.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
        return mockMvc.perform(post("/api/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON).content(body).with(remoteAddr(ip)));
    }

    private org.springframework.test.web.servlet.ResultActions postReset(String token, String newPassword, String ip) throws Exception {
        String body = "{\"token\":" + (token == null ? "null" : "\"" + token + "\"")
                + ",\"newPassword\":" + (newPassword == null ? "null" : "\"" + newPassword + "\"") + "}";
        return mockMvc.perform(post("/api/auth/reset-password")
                .contentType(MediaType.APPLICATION_JSON).content(body).with(remoteAddr(ip)));
    }

    private User createUser(boolean active) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User saved = userRepository.saveAndFlush(User.builder()
                .username("reset_" + suffix)
                .email("reset_" + suffix + "@chronicles.com")
                .passwordHash(passwordEncoder.encode(OLD_PASSWORD))
                .role(Role.ROLE_USER)
                .isActive(active)
                .tokenVersion(0)
                .build());
        createdUserIds.add(saved.getId());
        usedIdentifierHashes.add(sha256Hex(saved.getEmail()));
        usedIdentifierHashes.add(sha256Hex(saved.getActualUsername().toLowerCase()));
        return saved;
    }

    private String newIp() {
        String ip = "10." + (int) (Math.random() * 200 + 1) + "." + (int) (Math.random() * 250 + 1) + "." + (int) (Math.random() * 250 + 1);
        usedIps.add(ip);
        return ip;
    }

    private static RequestPostProcessor remoteAddr(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private String captureSingleLink(User user) {
        return captureLinks(user, 1).get(0);
    }

    private List<String> captureLinks(User user, int expectedCalls) {
        ArgumentCaptor<String> links = ArgumentCaptor.forClass(String.class);
        verify(emailService, times(expectedCalls))
                .sendPasswordResetLink(eq(user.getEmail()), eq(user.getActualUsername()), links.capture(), eq(30));
        return links.getAllValues();
    }

    private static String tokenOf(String link) {
        assertThat(link).startsWith(LINK_PREFIX);
        return link.substring(LINK_PREFIX.length());
    }

    private List<PasswordResetToken> tokensOf(User user) {
        return tokenRepository.findAll().stream().filter(t -> t.getUserId().equals(user.getId())).toList();
    }

    private void insertLoginLockout(String identifier) {
        jdbcTemplate.update(
                "INSERT INTO login_attempts (id, ip_address, identifier, attempt_count, blocked_until) VALUES (gen_random_uuid(), '*', ?, 10, now() + interval '15 minutes')",
                identifier);
    }

    private int loginLockoutCount(User user) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM login_attempts WHERE ip_address = '*' AND identifier IN (?, ?)",
                Integer.class, user.getEmail(), user.getActualUsername().toLowerCase());
        return count == null ? 0 : count;
    }

    private static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
