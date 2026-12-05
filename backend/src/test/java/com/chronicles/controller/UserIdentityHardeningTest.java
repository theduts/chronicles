package com.chronicles.controller;

import com.chronicles.dto.auth.LoginRequest;
import com.chronicles.dto.auth.RegisterRequest;
import com.chronicles.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes da Etapa 2 (integridade de identidade e migration V18).
 * Sem @Transactional para validar commits reais, corrida de cadastro e índice único.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UserIdentityHardeningTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<String> createdEmails = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (String email : createdEmails) {
            userRepository.findByEmail(email).ifPresent(userRepository::delete);
        }
        createdEmails.clear();
    }

    @Test
    @DisplayName("Cadastro de Joao com joao existente retorna 409 Conflict")
    void duplicateUsernameCaseInsensitiveReturns409() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String email1 = "joao1_" + suffix + "@chronicles.com";
        String email2 = "joao2_" + suffix + "@chronicles.com";
        createdEmails.add(email1);
        createdEmails.add(email2);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("joao_" + suffix, email1, "validpass123"))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("Joao_" + suffix, email2, "validpass123"))))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Login por JOAO encontra usuário cadastrado como joao")
    void loginByUsernameIsCaseInsensitive() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String email = "case_" + suffix + "@chronicles.com";
        String username = "joao_" + suffix;
        createdEmails.add(email);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(username, email, "validpass123"))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest(username.toUpperCase(), "validpass123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    @DisplayName("Cadastro simultâneo do mesmo username retorna um 201 e um 409 (sem 500)")
    void concurrentRegistrationOfSameUsernameReturnsOne201AndOne409() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String sharedUsername = "race_" + suffix;
        String email1 = "race1_" + suffix + "@chronicles.com";
        String email2 = "race2_" + suffix + "@chronicles.com";
        createdEmails.add(email1);
        createdEmails.add(email2);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Integer> f1 = pool.submit(() -> {
                ready.countDown();
                start.await();
                MvcResult res = mockMvc.perform(post("/api/auth/register")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new RegisterRequest(sharedUsername, email1, "validpass123"))))
                        .andReturn();
                return res.getResponse().getStatus();
            });
            Future<Integer> f2 = pool.submit(() -> {
                ready.countDown();
                start.await();
                MvcResult res = mockMvc.perform(post("/api/auth/register")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new RegisterRequest(sharedUsername.toUpperCase(), email2, "validpass123"))))
                        .andReturn();
                return res.getResponse().getStatus();
            });

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Integer> statuses = List.of(f1.get(30, TimeUnit.SECONDS), f2.get(30, TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("Usernames com '@', reservados ou fora do tamanho (3..30) recebem 400")
    void invalidUsernamesReturn400() throws Exception {
        List<String> invalid = List.of(
                "user@domain.com",
                "admin",
                "Mestre",
                "Suporte",
                "ab",
                "a".repeat(31),
                "invalid!name"
        );

        int idx = 0;
        for (String badUsername : invalid) {
            String email = "baduser_" + idx++ + "_" + UUID.randomUUID().toString().substring(0, 6) + "@chronicles.com";
            mockMvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new RegisterRequest(badUsername, email, "validpass123"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.username").exists());
        }
    }

    @Test
    @DisplayName("existsByUsernameLowerExcludingId permite trocar apenas a caixa do próprio username")
    void existsByUsernameLowerExcludingIdAllowsOwnCaseChange() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String email = "owncase_" + suffix + "@chronicles.com";
        String username = "khal_" + suffix;
        createdEmails.add(email);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(username, email, "validpass123"))))
                .andExpect(status().isCreated());

        var user = userRepository.findByEmail(email).orElseThrow();
        assertThat(userRepository.existsByUsernameLowerExcludingId(username.toUpperCase(), user.getId())).isFalse();
        assertThat(userRepository.existsByUsernameLowerExcludingId(username.toUpperCase(), UUID.randomUUID())).isTrue();
    }

    @Test
    @DisplayName("Migration V18 aplicada sobre base com duplicatas renomeia de forma determinística")
    void v18MigrationDeduplicatesDeterministically() throws Exception {
        String schema = "test_v18_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String migrationSql = new ClassPathResource("db/migration/V18__user_identity_hardening.sql")
                .getContentAsString(StandardCharsets.UTF_8);

        jdbcTemplate.execute("CREATE SCHEMA " + schema);
        try {
            jdbcTemplate.execute("CREATE TABLE " + schema + ".users (" +
                    "id UUID PRIMARY KEY, " +
                    "username VARCHAR(100) NOT NULL, " +
                    "email VARCHAR(255) NOT NULL, " +
                    "created_at TIMESTAMPTZ NOT NULL)");
            jdbcTemplate.execute("CREATE INDEX idx_users_username ON " + schema + ".users (username)");

            UUID id1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
            UUID id2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
            UUID id3 = UUID.fromString("00000000-0000-0000-0000-000000000003");
            UUID idExistingSuffix = UUID.fromString("00000000-0000-0000-0000-000000000004");

            // id1 é a mais antiga -> preserva "joao"
            // idExistingSuffix já ocupa "joao_2"
            // id2 ("Joao") deve pular "_2" e receber "Joao_3"
            // id3 ("JOAO") deve receber "JOAO_4"
            jdbcTemplate.update("INSERT INTO " + schema + ".users VALUES (?, ?, ?, '2026-01-01T00:00:00Z')",
                    id1, "joao", "a@example.com");
            jdbcTemplate.update("INSERT INTO " + schema + ".users VALUES (?, ?, ?, '2026-01-02T00:00:00Z')",
                    id2, "Joao", "b@example.com");
            jdbcTemplate.update("INSERT INTO " + schema + ".users VALUES (?, ?, ?, '2026-01-03T00:00:00Z')",
                    id3, "JOAO", "c@example.com");
            jdbcTemplate.update("INSERT INTO " + schema + ".users VALUES (?, ?, ?, '2026-01-04T00:00:00Z')",
                    idExistingSuffix, "joao_2", "d@example.com");

            jdbcTemplate.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) conn -> {
                try (var stmt = conn.createStatement()) {
                    stmt.execute("SET search_path TO " + schema);
                    try {
                        stmt.execute(migrationSql);
                    } finally {
                        stmt.execute("SET search_path TO public");
                    }
                }
                return null;
            });

            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT id, username, username_renamed_at, token_version FROM " + schema + ".users ORDER BY created_at ASC");

            assertThat(rows).hasSize(4);
            assertThat(rows.get(0).get("username")).isEqualTo("joao");
            assertThat(rows.get(0).get("username_renamed_at")).isNull();
            assertThat(rows.get(0).get("token_version")).isEqualTo(0);

            assertThat(rows.get(1).get("username")).isEqualTo("Joao_3");
            assertThat(rows.get(1).get("username_renamed_at")).isNotNull();

            assertThat(rows.get(2).get("username")).isEqualTo("JOAO_4");
            assertThat(rows.get(2).get("username_renamed_at")).isNotNull();

            assertThat(rows.get(3).get("username")).isEqualTo("joao_2");
            assertThat(rows.get(3).get("username_renamed_at")).isNull();
        } finally {
            jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }
}
