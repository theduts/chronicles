package com.chronicles.security;

import io.jsonwebtoken.io.DecodingException;
import io.jsonwebtoken.security.WeakKeyException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
}
