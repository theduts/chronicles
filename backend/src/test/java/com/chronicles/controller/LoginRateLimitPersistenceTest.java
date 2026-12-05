package com.chronicles.controller;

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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regressão do item 14 de decisions/info_alteration.md.
 *
 * <p>Esta classe <b>não</b> é {@code @Transactional} de propósito: cada requisição precisa fazer commit
 * de verdade, como em produção. Em {@link AuthControllerTest} a transação do teste envolve as chamadas
 * ao {@code LoginRateLimitService}, e o rollback provocado pela {@code LoginRateLimitException} fica
 * escondido até o fim do teste.
 */
@SpringBootTest
@AutoConfigureMockMvc
class LoginRateLimitPersistenceTest {

    // MockMvc usa 127.0.0.1 como endereço remoto por padrão.
    private static final String CLIENT_IP = "127.0.0.1";
    private static final String CORRECT_PASSWORD = "validpass123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LoginAttemptRepository loginAttemptRepository;

    @Autowired
    private LoginRateLimitService loginRateLimitService;

    private String email;

    @AfterEach
    void cleanUp() {
        if (email == null) {
            return;
        }
        loginAttemptRepository.findByIpAddressAndIdentifier(CLIENT_IP, email.toLowerCase(Locale.ROOT))
                .ifPresent(loginAttemptRepository::delete);
        userRepository.findByEmail(email).ifPresent(userRepository::delete);
    }

    @Test
    @DisplayName("Bloqueio após 3 falhas deve ser persistido e barrar inclusive a senha correta")
    void blockSurvivesCommitAndRejectsCorrectPassword() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        email = "persist_" + unique + "@chronicles.com";

        register(new RegisterRequest("persist_" + unique, email, CORRECT_PASSWORD));

        LoginRequest wrong = new LoginRequest(email, "wrongpass");
        login(wrong).andExpect(status().isUnauthorized());
        login(wrong).andExpect(status().isUnauthorized());
        login(wrong).andExpect(status().isTooManyRequests());

        // O bloqueio precisa estar gravado no banco depois que a requisição terminou.
        var attempt = loginAttemptRepository
                .findByIpAddressAndIdentifier(CLIENT_IP, email.toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new AssertionError(
                        "Nenhuma linha em login_attempts após 3 falhas"));
        assertNotNull(attempt.getBlockedUntil(),
                "blocked_until não foi persistido (rollback da transação de recordFailure). attempt_count="
                        + attempt.getAttemptCount());
        assertTrue(attempt.getAttemptCount() >= 3,
                "attempt_count deveria ser >= 3, mas é " + attempt.getAttemptCount());

        // Durante o bloqueio, nem a senha correta pode entrar.
        login(new LoginRequest(email, CORRECT_PASSWORD)).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("Falhas simultâneas são todas contadas, sem erro de constraint na primeira inserção")
    void concurrentFailuresAreAllCounted() throws Exception {
        email = "concurrent_" + UUID.randomUUID().toString().substring(0, 8) + "@chronicles.com";
        int threads = 8;

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    loginRateLimitService.recordFailure(CLIENT_IP, email);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS); // propaga qualquer exceção (ex.: violação de unique)
            }
        } finally {
            pool.shutdownNow();
        }

        var attempt = loginAttemptRepository
                .findByIpAddressAndIdentifier(CLIENT_IP, email.toLowerCase(Locale.ROOT))
                .orElseThrow();
        assertEquals(threads, attempt.getAttemptCount());
        assertNotNull(attempt.getBlockedUntil());
    }

    @Test
    @DisplayName("Identificador acima de 255 caracteres recebe 400 (antes: 500 sem contar a tentativa)")
    void oversizedIdentifierIsRejectedWithBadRequest() throws Exception {
        String oversized = "a".repeat(256);

        login(new LoginRequest(oversized, "whatever"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists());

        assertTrue(loginAttemptRepository.findByIpAddressAndIdentifier(CLIENT_IP, oversized).isEmpty());
    }

    @Test
    @DisplayName("Identificador com exatamente 255 caracteres continua sendo aceito e contado")
    void identifierAtLimitIsStillCounted() throws Exception {
        email = "b".repeat(255);

        login(new LoginRequest(email, "whatever")).andExpect(status().isUnauthorized());

        assertTrue(loginAttemptRepository.findByIpAddressAndIdentifier(CLIENT_IP, email).isPresent());
    }

    @Test
    @DisplayName("Senha acima de 1024 caracteres recebe 400")
    void oversizedPasswordIsRejectedWithBadRequest() throws Exception {
        login(new LoginRequest("someone@chronicles.com", "p".repeat(1025)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    private void register(RegisterRequest request) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
    }

    private ResultActions login(LoginRequest request) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }
}
