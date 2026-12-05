package com.chronicles.controller;

import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes da Etapa 3 (revogação de sessões via token_version e incremento atômico).
 * Sem @Transactional para validar commits reais e concorrência.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TokenVersionRevocationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (UUID id : createdUserIds) {
            userRepository.deleteById(id);
        }
        createdUserIds.clear();
    }

    private User createCommittedUser() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User saved = userRepository.saveAndFlush(User.builder()
                .username("ver_" + suffix)
                .email("ver_" + suffix + "@chronicles.com")
                .passwordHash(passwordEncoder.encode("validpass123"))
                .role(Role.ROLE_USER)
                .isActive(true)
                .tokenVersion(0)
                .build());
        createdUserIds.add(saved.getId());
        return saved;
    }

    @Test
    @DisplayName("Token sem claim ver é rejeitado pelo filtro JWT")
    void tokenWithoutVerClaimIsRejected() throws Exception {
        User user = createCommittedUser();
        String legacyToken = jwtService.generateToken(
                Map.of(JwtService.CLAIM_USER_ID, user.getId().toString()),
                user
        );

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + legacyToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Token com ver antigo após incremento é rejeitado e novo token continua válido")
    void staleTokenRejectedAfterIncrementAndFreshTokenWorks() throws Exception {
        User user = createCommittedUser();
        String oldToken = jwtService.generateToken(user);

        // Token atual funciona
        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isOk());

        // Incremento atômico em transação real
        transactionTemplate.executeWithoutResult(status -> userRepository.incrementTokenVersion(user.getId()));

        // Token anterior deixa de funcionar
        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isForbidden());

        // Novo token com ver=1 funciona
        User reloaded = userRepository.findById(user.getId()).orElseThrow();
        assertThat(reloaded.getTokenVersion()).isEqualTo(1);
        String newToken = jwtService.generateToken(reloaded);

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Dois incrementos simultâneos de token_version resultam em +2")
    void concurrentIncrementsResultInPlusTwo() throws Exception {
        User user = createCommittedUser();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Integer> f1 = pool.submit(() -> {
                ready.countDown();
                start.await();
                return transactionTemplate.execute(s -> userRepository.incrementTokenVersion(user.getId()));
            });
            Future<Integer> f2 = pool.submit(() -> {
                ready.countDown();
                start.await();
                return transactionTemplate.execute(s -> userRepository.incrementTokenVersion(user.getId()));
            });

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            assertThat(f1.get(30, TimeUnit.SECONDS)).isEqualTo(1);
            assertThat(f2.get(30, TimeUnit.SECONDS)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }

        User reloaded = userRepository.findById(user.getId()).orElseThrow();
        assertThat(reloaded.getTokenVersion()).isEqualTo(2);
    }
}
