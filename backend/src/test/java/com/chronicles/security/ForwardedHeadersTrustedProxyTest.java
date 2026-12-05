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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IP do cliente com {@code forward-headers-strategy: native} e a lista padrão de proxies confiáveis
 * (decisions/info_alteration.md §5.4). O teste conecta a partir de 127.0.0.1, que está na lista: ele faz o papel de
 * um proxy reverso em rede privada (Nginx no mesmo host, Docker, Kubernetes, balanceador de plataforma).
 *
 * <p>Precisa de um Tomcat real ({@code RANDOM_PORT}): o RemoteIpValve roda dentro do Tomcat e não participa dos
 * testes com MockMvc.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ForwardedHeadersTrustedProxyTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String identifier;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM login_attempts WHERE identifier = ?", identifier);
        jdbcTemplate.update("DELETE FROM login_attempts WHERE identifier = '*' AND ip_address LIKE '203.0.113.%'");
    }

    @Test
    @DisplayName("Atrás de proxy confiável, usa o IP que o proxy acrescentou e descarta o valor forjado pelo cliente")
    void trustedProxyAppendsRealClientIpAndForgedValueIsIgnored() {
        identifier = "proxy_" + UUID.randomUUID().toString().substring(0, 8) + "@chronicles.com";

        // O cliente forjou "6.6.6.6"; o proxy acrescentou o IP real (203.0.113.9) no fim, como fazem as plataformas
        failedLogin(identifier, "6.6.6.6, 203.0.113.9");

        assertThat(recordedIps(identifier)).containsExactly("203.0.113.9");
    }

    @Test
    @DisplayName("Trocar o X-Forwarded-For a cada tentativa não gera IPs novos quando o proxy acrescenta o IP real")
    void rotatingForgedHeaderDoesNotCreateNewIps() {
        identifier = "rotate_" + UUID.randomUUID().toString().substring(0, 8) + "@chronicles.com";

        failedLogin(identifier, "1.1.1.1, 203.0.113.9");
        failedLogin(identifier, "2.2.2.2, 203.0.113.9");
        failedLogin(identifier, "3.3.3.3, 203.0.113.9");

        assertThat(recordedIps(identifier)).containsExactly("203.0.113.9");
        Integer count = jdbcTemplate.queryForObject(
                "SELECT attempt_count FROM login_attempts WHERE identifier = ? AND ip_address = '203.0.113.9'",
                Integer.class, identifier);
        assertThat(count).isEqualTo(3);
    }

    private void failedLogin(String loginIdentifier, String forwardedFor) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Forwarded-For", forwardedFor);
        restTemplate.postForEntity("/api/auth/login",
                new HttpEntity<>(new LoginRequest(loginIdentifier, "wrong-password"), headers), String.class);
    }

    private List<String> recordedIps(String loginIdentifier) {
        return jdbcTemplate.queryForList(
                "SELECT ip_address FROM login_attempts WHERE identifier = ? AND ip_address <> '*'",
                String.class, loginIdentifier);
    }
}
