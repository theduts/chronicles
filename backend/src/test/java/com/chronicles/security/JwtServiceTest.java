package com.chronicles.security;

import io.jsonwebtoken.io.DecodingException;
import io.jsonwebtoken.security.WeakKeyException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    @Test
    @DisplayName("Chave Base64 válida de 256 bits passa na validação de startup")
    void validateSecret_validBase64Key_success() {
        JwtService jwtService = new JwtService();
        // 32 bytes (256 bits) codificados em base64 (44 chars com padding)
        ReflectionTestUtils.setField(jwtService, "secretKey", "dGVzdC1zZWNyZXQta2V5LTMyLWJ5dGVzLWxvbmctZXhhY3RseSE=");
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 86400000L);

        jwtService.validateSecret();

        String token = jwtService.generateToken(new org.springframework.security.core.userdetails.User("testuser", "pass", java.util.List.of()));
        assertThat(jwtService.extractUsername(token)).isEqualTo("testuser");
    }

    @Test
    @DisplayName("Chave vazia ou nula falha com IllegalStateException citando JWT_SECRET_KEY")
    void validateSecret_emptyOrNull_throwsIllegalStateException() {
        JwtService jwtService = new JwtService();

        ReflectionTestUtils.setField(jwtService, "secretKey", "");
        assertThatThrownBy(jwtService::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET_KEY");

        ReflectionTestUtils.setField(jwtService, "secretKey", "   ");
        assertThatThrownBy(jwtService::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET_KEY");

        ReflectionTestUtils.setField(jwtService, "secretKey", null);
        assertThatThrownBy(jwtService::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET_KEY");
    }

    @Test
    @DisplayName("Chave inválida com hífen (não-base64) falha com IllegalStateException envolvendo DecodingException")
    void validateSecret_invalidBase64_throwsIllegalStateException() {
        JwtService jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey", "change-me-generate-with-openssl-rand-hex-32");

        assertThatThrownBy(jwtService::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET_KEY")
                .hasCauseInstanceOf(DecodingException.class);
    }

    @Test
    @DisplayName("Chave fraca (< 256 bits) falha com IllegalStateException envolvendo WeakKeyException")
    void validateSecret_weakKey_throwsIllegalStateException() {
        JwtService jwtService = new JwtService();
        // 6 bytes em base64 ("secret")
        ReflectionTestUtils.setField(jwtService, "secretKey", "c2VjcmV0");

        assertThatThrownBy(jwtService::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET_KEY")
                .hasCauseInstanceOf(WeakKeyException.class);
    }

    @Test
    @DisplayName("Token com claim uid valida apenas o mesmo UUID e rejeita conta recadastrada com mesmo e-mail")
    void isTokenValid_checksUserIdClaim() {
        JwtService jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey", "dGVzdC1zZWNyZXQta2V5LTMyLWJ5dGVzLWxvbmctZXhhY3RseSE=");
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 86400000L);

        java.util.UUID originalId = java.util.UUID.randomUUID();
        java.util.UUID newId = java.util.UUID.randomUUID();

        com.chronicles.domain.User originalUser = com.chronicles.domain.User.builder()
                .id(originalId)
                .username("hero")
                .email("hero@chronicles.com")
                .passwordHash("hash")
                .build();

        com.chronicles.domain.User reregisteredUser = com.chronicles.domain.User.builder()
                .id(newId)
                .username("hero2")
                .email("hero@chronicles.com")
                .passwordHash("hash")
                .build();

        String token = jwtService.generateToken(originalUser);
        assertThat(jwtService.extractUserId(token)).isEqualTo(originalId.toString());
        assertThat(jwtService.isTokenValid(token, originalUser)).isTrue();
        assertThat(jwtService.isTokenValid(token, reregisteredUser)).isFalse();

        // Token legado sem claim uid também é rejeitado para usuário de domínio
        String legacyToken = jwtService.generateToken(
                new org.springframework.security.core.userdetails.User("hero@chronicles.com", "pass", java.util.List.of())
        );
        assertThat(jwtService.isTokenValid(legacyToken, originalUser)).isFalse();
    }

    @Test
    @DisplayName("Perfil prod recusa a chave padrão de desenvolvimento")
    void validateSecret_prodProfileWithDevKey_throwsIllegalStateException() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        JwtService jwtService = new JwtService(prodEnv);
        ReflectionTestUtils.setField(jwtService, "secretKey", JwtService.DEV_DEFAULT_SECRET_KEY);

        assertThatThrownBy(jwtService::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET_KEY")
                .hasMessageContaining("prod");
    }

    @Test
    @DisplayName("Perfil prod aceita chave forte diferente da chave de desenvolvimento")
    void validateSecret_prodProfileWithCustomKey_succeeds() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        JwtService jwtService = new JwtService(prodEnv);
        ReflectionTestUtils.setField(jwtService, "secretKey", "dGVzdC1zZWNyZXQta2V5LTMyLWJ5dGVzLWxvbmctZXhhY3RseSE=");

        jwtService.validateSecret();
    }

    @Test
    @DisplayName("Perfil padrão (dev) continua aceitando a chave de desenvolvimento")
    void validateSecret_defaultProfileWithDevKey_succeeds() {
        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles();
        JwtService jwtService = new JwtService(devEnv);
        ReflectionTestUtils.setField(jwtService, "secretKey", JwtService.DEV_DEFAULT_SECRET_KEY);

        jwtService.validateSecret();
    }

    @Test
    @DisplayName("Token com claim ver valida apenas a versão atual e rejeita versão antiga ou ausente")
    void isTokenValid_checksTokenVersionClaim() {
        JwtService jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey", "dGVzdC1zZWNyZXQta2V5LTMyLWJ5dGVzLWxvbmctZXhhY3RseSE=");
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 86400000L);

        java.util.UUID userId = java.util.UUID.randomUUID();
        com.chronicles.domain.User userV0 = com.chronicles.domain.User.builder()
                .id(userId)
                .username("hero")
                .email("hero@chronicles.com")
                .passwordHash("hash")
                .tokenVersion(0)
                .build();

        String tokenV0 = jwtService.generateToken(userV0);
        assertThat(jwtService.extractTokenVersion(tokenV0)).isEqualTo(0);
        assertThat(jwtService.isTokenValid(tokenV0, userV0)).isTrue();

        com.chronicles.domain.User userV1 = com.chronicles.domain.User.builder()
                .id(userId)
                .username("hero")
                .email("hero@chronicles.com")
                .passwordHash("hash")
                .tokenVersion(1)
                .build();

        // Token da versão 0 é rejeitado quando o usuário está na versão 1
        assertThat(jwtService.isTokenValid(tokenV0, userV1)).isFalse();

        // Novo token da versão 1 é aceito
        String tokenV1 = jwtService.generateToken(userV1);
        assertThat(jwtService.extractTokenVersion(tokenV1)).isEqualTo(1);
        assertThat(jwtService.isTokenValid(tokenV1, userV1)).isTrue();

        // Token com uid mas sem claim ver é rejeitado
        String tokenWithoutVer = jwtService.generateToken(
                java.util.Map.of(JwtService.CLAIM_USER_ID, userId.toString()),
                userV0
        );
        assertThat(jwtService.extractTokenVersion(tokenWithoutVer)).isNull();
        assertThat(jwtService.isTokenValid(tokenWithoutVer, userV0)).isFalse();
    }
}
