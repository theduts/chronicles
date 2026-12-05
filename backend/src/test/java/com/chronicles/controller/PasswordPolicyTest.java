package com.chronicles.controller;

import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.auth.LoginRequest;
import com.chronicles.dto.auth.RegisterRequest;
import com.chronicles.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes da Etapa 4 (política de senha: 8 chars .. 72 bytes UTF-8, lista de comuns, diferente de e-mail/username).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PasswordPolicyTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("Senha com 7 caracteres recebe 400")
    void sevenCharPasswordReturns400() throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 6);
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("p7_" + u, "p7_" + u + "@chronicles.com", "Abc123!"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    @DisplayName("Senha comum da lista (mesmo variando maiúsculas) recebe 400")
    void commonPasswordCaseInsensitiveReturns400() throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 6);
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("pcom_" + u, "pcom_" + u + "@chronicles.com", "PassWord"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Esta senha é muito comum. Escolha uma senha mais segura."));
    }

    @Test
    @DisplayName("Senha igual ao e-mail, parte local do e-mail ou username recebe 400")
    void passwordMatchingIdentityReturns400() throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 6);
        String username = "guerreiro_" + u;
        String localPart = "cavaleiro_" + u;
        String email = localPart + "@chronicles.com";

        // Igual ao e-mail
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(username, email, email.toUpperCase()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("A senha não pode ser igual ao seu e-mail ou nome de usuário."));

        // Igual à parte local do e-mail
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(username, email, localPart.toUpperCase()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("A senha não pode ser igual ao seu e-mail ou nome de usuário."));

        // Igual ao username
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(username, email, username.toUpperCase()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("A senha não pode ser igual ao seu e-mail ou nome de usuário."));
    }

    @Test
    @DisplayName("Senha com exatamente 72 bytes UTF-8 contendo acentos é aceita; 73 bytes recebe 400")
    void exact72Utf8BytesAcceptedAnd73Rejected() throws Exception {
        // 'é' ocupa 2 bytes em UTF-8: 36 * 'é' = 72 bytes exatos
        String pwd72Bytes = "é".repeat(36);
        assertThat(pwd72Bytes.getBytes(StandardCharsets.UTF_8).length).isEqualTo(72);

        // 36 * 'é' + 'x' = 73 bytes
        String pwd73Bytes = pwd72Bytes + "x";
        assertThat(pwd73Bytes.getBytes(StandardCharsets.UTF_8).length).isEqualTo(73);

        String u1 = UUID.randomUUID().toString().substring(0, 6);
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("p72_" + u1, "p72_" + u1 + "@chronicles.com", pwd72Bytes))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty());

        String u2 = UUID.randomUUID().toString().substring(0, 6);
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("p73_" + u2, "p73_" + u2 + "@chronicles.com", pwd73Bytes))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("A senha não pode exceder 72 bytes."));
    }

    @Test
    @DisplayName("Conta legada com senha de 6 caracteres continua conseguindo fazer login")
    void legacySixCharPasswordCanStillLogin() throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 6);
        String email = "leg6_" + u + "@chronicles.com";

        userRepository.saveAndFlush(User.builder()
                .username("leg6_" + u)
                .email(email)
                .passwordHash(passwordEncoder.encode("abc123"))
                .role(Role.ROLE_USER)
                .isActive(true)
                .tokenVersion(0)
                .build());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(email, "abc123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }
}
