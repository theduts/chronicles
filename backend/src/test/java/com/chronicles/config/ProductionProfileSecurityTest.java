package com.chronicles.config;

import com.chronicles.ChroniclesApplication;
import com.chronicles.security.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes do perfil de produção (Etapa 1):
 * - /actuator/health responde 200 sem autenticação e sem detalhes;
 * - /v3/api-docs responde 404 (Swagger desabilitado);
 * - contexto com perfil prod sem JWT_SECRET_KEY ou com a chave de dev não sobe.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
@TestPropertySource(properties = {
        "JWT_SECRET_KEY=dGVzdC1wcm9kLXNlY3JldC1rZXktMzItYnl0ZXMtbG9uZy1leGFjdGx5IQ=="
})
class ProductionProfileSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("/actuator/health responde 200 sem autenticação e não expõe detalhes")
    void actuatorHealthReturnsUpWithoutDetails() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    @DisplayName("/v3/api-docs responde 404 no perfil prod (Swagger desabilitado)")
    void swaggerApiDocsIsDisabledInProd() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Contexto com perfil prod e sem JWT_SECRET_KEY falha ao subir")
    void prodContextFailsWithoutJwtSecretKey() {
        assertThatThrownBy(() -> new SpringApplicationBuilder(ChroniclesApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("prod")
                .properties(
                        "spring.config.location=classpath:/application.yml,classpath:/application-prod.yml",
                        "spring.datasource.url=jdbc:postgresql://localhost:4321/chronicles_test",
                        "minio.bootstrap-bucket=false"
                )
                .run())
                .isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("Contexto com perfil prod e chave de dev conhecida falha ao subir")
    void prodContextFailsWithDevDefaultKey() {
        assertThatThrownBy(() -> new SpringApplicationBuilder(ChroniclesApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("prod")
                .properties(
                        "spring.config.location=classpath:/application.yml,classpath:/application-prod.yml",
                        "spring.datasource.url=jdbc:postgresql://localhost:4321/chronicles_test",
                        "minio.bootstrap-bucket=false",
                        "JWT_SECRET_KEY=" + JwtService.DEV_DEFAULT_SECRET_KEY
                )
                .run())
                .isInstanceOf(Exception.class);
    }
}
