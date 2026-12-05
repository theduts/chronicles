package com.chronicles.controller;

import com.chronicles.domain.CredentialChangeAttempt;
import com.chronicles.domain.CredentialChangeAttemptId;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.account.ChangeEmailRequest;
import com.chronicles.dto.account.ChangePasswordRequest;
import com.chronicles.dto.account.ChangeUsernameRequest;
import com.chronicles.dto.account.DeleteAccountRequest;
import com.chronicles.dto.account.RevokeSessionsRequest;
import com.chronicles.repository.CredentialChangeAttemptRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes da Etapa 5 (alteração de username, e-mail, senha e revogação de sessões).
 * Sem @Transactional para validar commits reais de rate limit e revogação de JWT.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccountSettingsControllerTest {

    private static final String INITIAL_PASSWORD = "chronicles-pass-2026";
    private static final String NEW_PASSWORD = "chronicles-nova-2027";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CredentialChangeAttemptRepository attemptRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        transactionTemplate.executeWithoutResult(status -> {
            for (UUID id : createdUserIds) {
                attemptRepository.deleteByUserId(id);
                userRepository.findById(id).ifPresent(userRepository::delete);
            }
        });
        createdUserIds.clear();
    }

    private User createCommittedUser(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        User saved = userRepository.saveAndFlush(User.builder()
                .username(prefix + "_" + suffix)
                .email(prefix + "_" + suffix + "@chronicles.com")
                .passwordHash(passwordEncoder.encode(INITIAL_PASSWORD))
                .role(Role.ROLE_USER)
                .isActive(true)
                .tokenVersion(0)
                .build());
        createdUserIds.add(saved.getId());
        return saved;
    }

    @Test
    @DisplayName("PATCH /me/username: caminho feliz, troca de caixa do próprio nome e conflito 409")
    void changeUsernameHappyPathOwnCaseAndConflict() throws Exception {
        User user1 = createCommittedUser("uname1");
        User user2 = createCommittedUser("uname2");
        String token1 = jwtService.generateToken(user1);

        // Trocar só a caixa do próprio username -> 200
        String upperSelf = user1.getActualUsername().toUpperCase();
        mockMvc.perform(patch("/api/users/me/username")
                        .header("Authorization", "Bearer " + token1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangeUsernameRequest(upperSelf))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(upperSelf));

        // Usar username de outra conta -> 409
        mockMvc.perform(patch("/api/users/me/username")
                        .header("Authorization", "Bearer " + token1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangeUsernameRequest(user2.getActualUsername()))))
                .andExpect(status().isConflict());

        // Caminho feliz: novo username livre -> 200
        String freshName = "novo_" + UUID.randomUUID().toString().substring(0, 6);
        mockMvc.perform(patch("/api/users/me/username")
                        .header("Authorization", "Bearer " + token1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangeUsernameRequest("  " + freshName + "  "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(freshName));
    }

    @Test
    @DisplayName("PATCH /me/email: caminho feliz revoga token antigo e novo token funciona")
    void changeEmailRevokesOldTokenAndReturnsWorkingNewToken() throws Exception {
        User user = createCommittedUser("chemail");
        String oldToken = jwtService.generateToken(user);
        String newEmail = "updated_" + UUID.randomUUID().toString().substring(0, 6) + "@chronicles.com";

        MvcResult result = mockMvc.perform(patch("/api/users/me/email")
                        .header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangeEmailRequest(INITIAL_PASSWORD, "  " + newEmail.toUpperCase() + " "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmail))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        String newToken = body.get("token").asText();

        // Token anterior deixa de funcionar
        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isForbidden());

        // Novo token funciona
        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmail));
    }

    @Test
    @DisplayName("PATCH /me/email: 409 não penaliza senha, mas 6ª tentativa na hora retorna 429")
    void changeEmailConflictDoesNotPenalizePasswordButCountsTowardHourlyLimit() throws Exception {
        User user = createCommittedUser("emlim");
        User other = createCommittedUser("emother");
        String token = jwtService.generateToken(user);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(patch("/api/users/me/email")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new ChangeEmailRequest(INITIAL_PASSWORD, other.getEmail()))))
                    .andExpect(status().isConflict());
        }

        // Nenhum registro de falha de senha foi criado
        assertThat(attemptRepository.findById(
                new CredentialChangeAttemptId(user.getId(), CredentialChangeAttempt.KIND_PASSWORD_CHECK))).isEmpty();

        // 6ª tentativa na mesma hora -> 429 + Retry-After
        mockMvc.perform(patch("/api/users/me/email")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangeEmailRequest(INITIAL_PASSWORD, other.getEmail()))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    @DisplayName("PATCH /me/password: caminho feliz atualiza hash, password_changed_at, revoga token antigo e retorna novo token")
    void changePasswordHappyPathRevokesOldTokenAndSetsPasswordChangedAt() throws Exception {
        User user = createCommittedUser("chpwd");
        String oldToken = jwtService.generateToken(user);

        // Nova senha igual à atual -> 400
        mockMvc.perform(patch("/api/users/me/password")
                        .header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangePasswordRequest(INITIAL_PASSWORD, INITIAL_PASSWORD))))
                .andExpect(status().isBadRequest());

        // Troca válida -> 200 + token novo
        MvcResult res = mockMvc.perform(patch("/api/users/me/password")
                        .header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangePasswordRequest(INITIAL_PASSWORD, NEW_PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        String newToken = objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();

        User reloaded = userRepository.findById(user.getId()).orElseThrow();
        assertThat(reloaded.getPasswordChangedAt()).isNotNull();
        assertThat(passwordEncoder.matches(NEW_PASSWORD, reloaded.getPasswordHash())).isTrue();

        // Token antigo revogado; novo token válido
        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Senha atual errada retorna 403 com commit real e 3ª falha bloqueia com 429 + Retry-After")
    void wrongCurrentPasswordPersistsAndBlocksOnThirdFailure() throws Exception {
        User user = createCommittedUser("wrongp");
        String token = jwtService.generateToken(user);

        mockMvc.perform(post("/api/users/me/sessions/revoke-all")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RevokeSessionsRequest("senha-errada-1"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/users/me/sessions/revoke-all")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RevokeSessionsRequest("senha-errada-2"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/users/me/sessions/revoke-all")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RevokeSessionsRequest("senha-errada-3"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        var persisted = attemptRepository.findById(
                new CredentialChangeAttemptId(user.getId(), CredentialChangeAttempt.KIND_PASSWORD_CHECK)).orElseThrow();
        assertThat(persisted.getAttemptCount()).isEqualTo(3);
        assertThat(persisted.getBlockedUntil()).isNotNull();

        // Durante o bloqueio, nem a senha correta passa
        mockMvc.perform(post("/api/users/me/sessions/revoke-all")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RevokeSessionsRequest(INITIAL_PASSWORD))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    @DisplayName("POST /me/sessions/revoke-all revoga token antigo e retorna novo token válido")
    void revokeAllSessionsRevokesOldTokenAndReturnsNewToken() throws Exception {
        User user = createCommittedUser("revoke");
        String oldToken = jwtService.generateToken(user);

        MvcResult res = mockMvc.perform(post("/api/users/me/sessions/revoke-all")
                        .header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RevokeSessionsRequest(INITIAL_PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        String newToken = objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();

        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Exclusão de conta remove registros em credential_change_attempts")
    void accountDeletionCleansUpCredentialChangeAttempts() throws Exception {
        User user = createCommittedUser("delatt");
        String token = jwtService.generateToken(user);

        // Gera uma tentativa em credential_change_attempts
        mockMvc.perform(post("/api/users/me/sessions/revoke-all")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RevokeSessionsRequest("errada"))))
                .andExpect(status().isForbidden());

        assertThat(attemptRepository.findById(
                new CredentialChangeAttemptId(user.getId(), CredentialChangeAttempt.KIND_PASSWORD_CHECK))).isPresent();

        // Exclui a conta
        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DeleteAccountRequest(INITIAL_PASSWORD, user.getEmail()))))
                .andExpect(status().isNoContent());

        assertThat(attemptRepository.findById(
                new CredentialChangeAttemptId(user.getId(), CredentialChangeAttempt.KIND_PASSWORD_CHECK))).isEmpty();
    }
}
