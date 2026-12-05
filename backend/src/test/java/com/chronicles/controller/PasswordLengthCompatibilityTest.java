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

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifica o comportamento de senhas com mais de 72 bytes (limite interno do bcrypt)
 * após o upgrade do Spring Boot para 3.3.13 (patch do CVE-2025-22228).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PasswordLengthCompatibilityTest {

    private static final String LONG_PASSWORD_80_BYTES = "A".repeat(72) + "12345678";
    private static final String LONG_PASSWORD_PREFIX_72_BYTES = "A".repeat(72);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("Cadastro com senha acima de 72 bytes é rejeitado com 400 após o upgrade")
    void registerWithOver72BytePasswordIsRejected() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        String email = "longpwd_" + unique + "@chronicles.com";

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("longpwd_" + unique, email, LONG_PASSWORD_80_BYTES))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Conta legada com hash bcrypt gerado antes do upgrade continua conseguindo logar com senha > 72 bytes")
    void legacyAccountWithOver72BytePasswordCanLogin() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        String email = "legacylong_" + unique + "@chronicles.com";

        // Em bcrypt pré-patch, o hash de uma senha de 80 bytes é idêntico ao hash dos primeiros 72 bytes.
        User legacyUser = User.builder()
                .username("legacylong_" + unique)
                .email(email)
                .passwordHash(passwordEncoder.encode(LONG_PASSWORD_PREFIX_72_BYTES))
                .role(Role.ROLE_USER)
                .isActive(true)
                .build();
        userRepository.saveAndFlush(legacyUser);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest(email, LONG_PASSWORD_80_BYTES))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest(email, "B".repeat(72) + "12345678"))))
                .andExpect(status().isUnauthorized());
    }
}
