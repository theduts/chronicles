package com.chronicles.controller;

import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TextLimitsValidationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CharacterRepository characterRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User testUser;
    private String jwtToken;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        testUser = userRepository.save(User.builder()
                .username("validator_" + unique)
                .email("validator_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        jwtToken = "Bearer " + jwtService.generateToken(testUser);
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM character_review_tickets");
        jdbcTemplate.update("DELETE FROM characters");
        jdbcTemplate.update("DELETE FROM users");
    }

    private CharacterRequest.CharacterRequestBuilder baseRequestBuilder() {
        return CharacterRequest.builder()
                .name("Herói Base")
                .race("Humano")
                .classKit("Guerreiro")
                .level(1)
                .xp(0);
    }

    @Test
    @DisplayName("name com 50 caracteres é aceito (201); com 51 é recusado com 400 e mensagem exata")
    void shouldEnforceNameLengthBoundaries() throws Exception {
        String name50 = "A".repeat(50);
        CharacterRequest req50 = baseRequestBuilder().name(name50).build();

        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req50)))
                .andExpect(status().isCreated());

        String name51 = "A".repeat(51);
        CharacterRequest req51 = baseRequestBuilder().name(name51).build();

        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req51)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("O nome do personagem não pode exceder 50 caracteres"));
    }

    @Test
    @DisplayName("background com 50.000 caracteres é aceito (201); com 50.001 é recusado com 400 e mensagem exata")
    void shouldEnforceBackgroundLengthBoundaries() throws Exception {
        String bg50k = "B".repeat(50_000);
        CharacterRequest req50k = baseRequestBuilder().background(bg50k).build();

        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req50k)))
                .andExpect(status().isCreated());

        String bg50kPlus1 = "B".repeat(50_001);
        CharacterRequest req50kPlus1 = baseRequestBuilder().background(bg50kPlus1).build();

        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req50kPlus1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.background").value("A história do personagem não pode exceder 50.000 caracteres"));
    }

    @Test
    @DisplayName("descricaoEfeitos com 301 caracteres é recusado com 400")
    void shouldRejectOversizedDescricaoEfeitos() throws Exception {
        CharacterRequest req = baseRequestBuilder()
                .descricaoEfeitos("D".repeat(301))
                .build();

        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.descricaoEfeitos").value("A descrição dos efeitos não pode exceder 300 caracteres"));
    }

    @Test
    @DisplayName("item de aprimoramentosPositivos com 301 caracteres é recusado com 400")
    void shouldRejectOversizedAprimoramentoItem() throws Exception {
        CharacterRequest req = baseRequestBuilder()
                .aprimoramentosPositivos(List.of("E".repeat(301)))
                .build();

        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("ficha serializada acima de 512 KB é recusada com 400 e detail de erro de classe")
    void shouldRejectOversizedSheetJson() throws Exception {
        List<Object> items = new ArrayList<>();
        // Cada string tem ~1000 bytes; 550 itens geram > 550 KB de JSON
        String largeChunk = "X".repeat(1000);
        for (int i = 0; i < 550; i++) {
            items.add(largeChunk);
        }

        CharacterRequest req = baseRequestBuilder()
                .items(items)
                .build();

        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("A ficha está grande demais para salvar. Remova textos longos ou itens em excesso."));

        assertThat(characterRepository.findAllByUserId(testUser.getId())).isEmpty();
    }

    @Test
    @DisplayName("name nulo mantém a mensagem @NotBlank existente")
    void shouldKeepExistingNotBlankMessageForName() throws Exception {
        CharacterRequest req = baseRequestBuilder().name(null).build();

        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("O nome do personagem é obrigatório"));
    }
}
