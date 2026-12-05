package com.chronicles.security;

import com.chronicles.dto.auth.LoginRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Backend exposto direto na internet, sem proxy (decisions/info_alteration.md §5.4). A lista de proxies confiáveis
 * é trocada por um endereço que não é o do teste, então 127.0.0.1 passa a valer como um cliente qualquer da
 * internet: o X-Forwarded-For que ele manda tem de ser ignorado.
 *
 * <p>Precisa de um Tomcat real ({@code RANDOM_PORT}): o RemoteIpValve não participa dos testes com MockMvc.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "server.tomcat.remoteip.internal-proxies=192\\.0\\.2\\.1")
class ForwardedHeadersDirectExposureTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String identifier;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM login_attempts WHERE identifier = ?", identifier);
    }

    @Test
    @DisplayName("Sem proxy confiável, o X-Forwarded-For do cliente é ignorado e vale o IP da conexão")
    void forgedHeaderFromUntrustedClientIsIgnored() {
        identifier = "direct_" + UUID.randomUUID().toString().substring(0, 8) + "@chronicles.com";

        failedLogin(identifier, "203.0.113.1");
        failedLogin(identifier, "203.0.113.2");
        failedLogin(identifier, "203.0.113.3");

        List<String> ips = jdbcTemplate.queryForList(
                "SELECT ip_address FROM login_attempts WHERE identifier = ? AND ip_address <> '*'",
                String.class, identifier);
        assertThat(ips).hasSize(1);
        assertThat(ips.get(0)).isIn("127.0.0.1", "0:0:0:0:0:0:0:1");

        // As 3 tentativas caíram no mesmo IP: a 3ª atinge o primeiro nível de bloqueio
        Integer count = jdbcTemplate.queryForObject(
                "SELECT attempt_count FROM login_attempts WHERE identifier = ? AND ip_address = ?",
                Integer.class, identifier, ips.get(0));
        assertThat(count).isEqualTo(3);
    }

    private void failedLogin(String loginIdentifier, String forwardedFor) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Forwarded-For", forwardedFor);
        restTemplate.postForEntity("/api/auth/login",
                new HttpEntity<>(new LoginRequest(loginIdentifier, "wrong-password"), headers), String.class);
    }
}
