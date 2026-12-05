package com.chronicles.repository;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Utf8CatalogEncodingTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("Database catalogs (system_rules and bestiary_monsters) must contain valid UTF-8 with no '??' corruption")
    void catalogsMustHaveCleanUtf8Encoding() {
        Integer corruptedRules = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM system_rules WHERE title LIKE '%??%' OR description LIKE '%??%' OR data::text LIKE '%??%'",
                Integer.class
        );
        assertThat(corruptedRules).isZero();

        Integer corruptedBestiary = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bestiary_monsters WHERE is_official = TRUE AND row_to_json(bestiary_monsters)::text LIKE '%??%'",
                Integer.class
        );
        assertThat(corruptedBestiary).isZero();

        Integer officialCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bestiary_monsters WHERE is_official = TRUE AND campaign_id IS NULL",
                Integer.class
        );
        assertThat(officialCount).isEqualTo(295);

        Integer aguaVivaCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bestiary_monsters WHERE is_official = TRUE AND name = 'Água-Viva'",
                Integer.class
        );
        assertThat(aguaVivaCount).isEqualTo(1);

        Integer anaoCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bestiary_monsters WHERE is_official = TRUE AND name = 'Anão'",
                Integer.class
        );
        assertThat(anaoCount).isEqualTo(1);

        String familiaresLabel = jdbcTemplate.queryForObject(
                "SELECT data -> 'familiares' ->> 'nome' FROM system_rules WHERE system_slug = 'daemon' AND rule_key = 'aprimoramentos'",
                String.class
        );
        assertThat(familiaresLabel).isEqualTo("Familiares (Requer Poderes Mágicos)");
    }

    @Test
    @DisplayName("GET /api/rules/itens must return accented Portuguese items like 'Peitoral de Aço' in UTF-8")
    void rulesApiMustReturnAccentedUtf8Strings() throws Exception {
        String body = mockMvc.perform(get("/api/rules/itens"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("Peitoral de Aço");
        assertThat(body).contains("Açoite");
        assertThat(body).doesNotContain("A??o");
        assertThat(body).doesNotContain("??");
    }
}
