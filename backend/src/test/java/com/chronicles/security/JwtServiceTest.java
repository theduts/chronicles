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
        // 32 bytes (256 bits) codificados em base64
        ReflectionTestUtils.setField(jwtService, "secretKey", "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970");
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 86400000L);

        jwtService.validateSecret();

        String token = jwtService.generateToken(new org.springframework.security.core.userdetails.User("testuser", "pass", java.util.List.of()));
        assertThat(jwtService.extractUsername(token)).isEqualTo("testuser");
    }

    @Test
    @DisplayName("Chave inválida com hífen (não-base64) falha imediatamente no validateSecret")
    void validateSecret_invalidBase64_throwsDecodingException() {
        JwtService jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey", "change-me-generate-with-openssl-rand-hex-32");

        assertThatThrownBy(jwtService::validateSecret)
                .isInstanceOf(DecodingException.class);
    }

    @Test
    @DisplayName("Chave fraca (< 256 bits) falha imediatamente no validateSecret")
    void validateSecret_weakKey_throwsWeakKeyException() {
        JwtService jwtService = new JwtService();
        // 8 bytes em base64
        ReflectionTestUtils.setField(jwtService, "secretKey", "c2VjcmV0");

        assertThatThrownBy(jwtService::validateSecret)
                .isInstanceOf(WeakKeyException.class);
    }
}
