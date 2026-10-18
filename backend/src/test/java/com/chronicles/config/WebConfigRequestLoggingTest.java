package com.chronicles.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.CommonsRequestLoggingFilter;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class WebConfigRequestLoggingTest {

    private final CommonsRequestLoggingFilter filter = new WebConfig().requestLoggingFilter();

    private Logger filterLogger;
    private Level originalLevel;

    @BeforeEach
    void enableDebugLogging() {
        // Without the Spring context the default level is INFO; application.yml sets
        // com.chronicles to DEBUG, so reproduce that for the filter's logger.
        filterLogger = (Logger) LoggerFactory.getLogger(filter.getClass());
        originalLevel = filterLogger.getLevel();
        filterLogger.setLevel(Level.DEBUG);
    }

    @AfterEach
    void restoreLogging() {
        filterLogger.setLevel(originalLevel);
    }

    private void send(String uri, String json) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.setContent(json.getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        // the payload is only cached once the downstream chain reads the body
        FilterChain chain = (req, res) -> req.getInputStream().readAllBytes();
        filter.doFilter(request, response, chain);
    }

    @Test
    @DisplayName("POST /api/campaigns/{id}/invites: o e-mail do convite não vai para o log")
    void inviteRoute_emailNotLogged(CapturedOutput output) throws Exception {
        String email = "secret-" + UUID.randomUUID() + "@example.com";

        send("/api/campaigns/" + UUID.randomUUID() + "/invites", "{\"email\":\"" + email + "\"}");

        assertThat(output.getAll()).doesNotContain(email);
    }

    @Test
    @DisplayName("POST /api/campaigns/join: continua logado com o prefixo REQUEST DATA e o payload")
    void joinRoute_stillLogged(CapturedOutput output) throws Exception {
        String marker = "secret-" + UUID.randomUUID() + "@example.com";

        send("/api/campaigns/join", "{\"email\":\"" + marker + "\"}");

        assertThat(output.getAll()).contains("REQUEST DATA: ").contains(marker);
    }
}
