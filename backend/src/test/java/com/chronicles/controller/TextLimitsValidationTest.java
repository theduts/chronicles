package com.chronicles.controller;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Character;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.CampaignChronicleCreateDTO;
import com.chronicles.dto.CampaignLoreCreateDTO;
import com.chronicles.dto.CampaignNpcCreateDTO;
import com.chronicles.dto.bestiary.BestiaryRequest;
import com.chronicles.dto.campaign.CampaignRequest;
import com.chronicles.dto.campaign.UpdateCampaignLoreRequest;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.dto.contract.ContractRequest;
import com.chronicles.dto.note.NoteRequest;
import com.chronicles.dto.spell.SpellRequest;
import com.chronicles.repository.CampaignRepository;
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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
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
    private CampaignRepository campaignRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User testUser;
    private String jwtToken;
    private Campaign testCampaign;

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

        testCampaign = campaignRepository.save(Campaign.builder()
                .name("Campanha Teste")
                .dm(testUser)
                .inviteCode("VL" + unique.substring(0, 6))
                .build());
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM notes WHERE user_id = ?", testUser.getId());
        jdbcTemplate.update("DELETE FROM contracts WHERE campaign_id IN (SELECT id FROM campaigns WHERE dm_id = ?)", testUser.getId());
        jdbcTemplate.update("DELETE FROM campaign_chronicles WHERE campaign_id IN (SELECT id FROM campaigns WHERE dm_id = ?)", testUser.getId());
        jdbcTemplate.update("DELETE FROM campaign_lore WHERE campaign_id IN (SELECT id FROM campaigns WHERE dm_id = ?)", testUser.getId());
        jdbcTemplate.update("DELETE FROM campaign_npcs WHERE campaign_id IN (SELECT id FROM campaigns WHERE dm_id = ?)", testUser.getId());
        jdbcTemplate.update("DELETE FROM bestiary_monsters WHERE is_official = FALSE AND (campaign_id IS NULL OR campaign_id IN (SELECT id FROM campaigns WHERE dm_id = ?))", testUser.getId());
        jdbcTemplate.update("DELETE FROM spells WHERE is_official = FALSE");
        jdbcTemplate.update("DELETE FROM character_review_tickets WHERE character_id IN (SELECT id FROM characters WHERE user_id = ?)", testUser.getId());
        jdbcTemplate.update("DELETE FROM campaign_players WHERE user_id = ? OR campaign_id IN (SELECT id FROM campaigns WHERE dm_id = ?)", testUser.getId(), testUser.getId());
        jdbcTemplate.update("DELETE FROM characters WHERE user_id = ?", testUser.getId());
        jdbcTemplate.update("DELETE FROM campaigns WHERE dm_id = ?", testUser.getId());
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", testUser.getId());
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

    @Test
    @DisplayName("Campanha: PUT com nome 51 caracteres é recusado com 400")
    void shouldEnforceCampaignTextLimits() throws Exception {
        CampaignRequest req = CampaignRequest.builder()
                .name("A".repeat(51))
                .build();

        mockMvc.perform(put("/api/campaigns/" + testCampaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("O nome da campanha não pode exceder 50 caracteres"));
    }

    @Test
    @DisplayName("Campanha Lore PATCH: 50.000 caracteres é aceito (200); 50.001 caracteres é recusado com 400")
    void shouldEnforceCampaignLorePatchLimits() throws Exception {
        UpdateCampaignLoreRequest req50k = new UpdateCampaignLoreRequest("L".repeat(50_000));
        mockMvc.perform(patch("/api/campaigns/" + testCampaign.getId() + "/lore")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req50k)))
                .andExpect(status().isOk());

        UpdateCampaignLoreRequest req50kPlus1 = new UpdateCampaignLoreRequest("L".repeat(50_001));
        mockMvc.perform(patch("/api/campaigns/" + testCampaign.getId() + "/lore")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req50kPlus1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.lore").value("A história da campanha não pode exceder 50.000 caracteres"));
    }

    @Test
    @DisplayName("NPC: nome 51, descrição 301, notas 301 e data > 64 KB são recusados com 400")
    void shouldEnforceCampaignNpcLimits() throws Exception {
        CampaignNpcCreateDTO reqName51 = CampaignNpcCreateDTO.builder().name("A".repeat(51)).build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/npcs")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqName51)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("O nome não pode exceder 50 caracteres"));

        CampaignNpcCreateDTO reqDesc301 = CampaignNpcCreateDTO.builder().name("NPC").description("D".repeat(301)).build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/npcs")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqDesc301)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.description").value("A descrição não pode exceder 300 caracteres"));

        CampaignNpcCreateDTO reqNotes301 = CampaignNpcCreateDTO.builder().name("NPC").notes("N".repeat(301)).build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/npcs")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqNotes301)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.notes").value("As anotações não podem exceder 300 caracteres"));

        CampaignNpcCreateDTO reqDataOversized = CampaignNpcCreateDTO.builder()
                .name("NPC")
                .data(Map.of("key", "X".repeat(70_000)))
                .build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/npcs")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqDataOversized)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.data").value("Os dados adicionais não podem exceder 64 KB"));
    }

    @Test
    @DisplayName("Lore: título 51 é recusado; descrição 300 é aceita (201); descrição 301 em persona e geografia é recusada")
    void shouldEnforceCampaignLoreLimits() throws Exception {
        CampaignLoreCreateDTO reqTitle51 = CampaignLoreCreateDTO.builder()
                .category("geografia")
                .title("T".repeat(51))
                .build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/lore")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqTitle51)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.title").value("O título não pode exceder 50 caracteres"));

        CampaignLoreCreateDTO reqDesc300 = CampaignLoreCreateDTO.builder()
                .category("geografia")
                .title("Lugar")
                .description("D".repeat(300))
                .build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/lore")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqDesc300)))
                .andExpect(status().isCreated());

        CampaignLoreCreateDTO reqPersona301 = CampaignLoreCreateDTO.builder()
                .category("persona")
                .title("Persona")
                .description("P".repeat(301))
                .build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/lore")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqPersona301)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.description").value("A descrição não pode exceder 300 caracteres"));

        CampaignLoreCreateDTO reqGeo301 = CampaignLoreCreateDTO.builder()
                .category("geografia")
                .title("Montanha")
                .description("G".repeat(301))
                .build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/lore")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqGeo301)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.description").value("A descrição não pode exceder 300 caracteres"));
    }

    @Test
    @DisplayName("Crônica: título 51, local 51, missão 51 e narrativa 50.001 são recusados com 400")
    void shouldEnforceCampaignChronicleLimits() throws Exception {
        CampaignChronicleCreateDTO reqTitle51 = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("T".repeat(51))
                .narrative("Narrativa")
                .build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/chronicles")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqTitle51)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.title").value("O título não pode exceder 50 caracteres"));

        CampaignChronicleCreateDTO reqLocation51 = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão")
                .location("L".repeat(51))
                .narrative("Narrativa")
                .build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/chronicles")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqLocation51)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.location").value("O local não pode exceder 50 caracteres"));

        CampaignChronicleCreateDTO reqMission51 = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão")
                .mission("M".repeat(51))
                .narrative("Narrativa")
                .build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/chronicles")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqMission51)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.mission").value("A missão não pode exceder 50 caracteres"));

        CampaignChronicleCreateDTO reqNarrative50k1 = CampaignChronicleCreateDTO.builder()
                .sessionNumber(1)
                .title("Sessão")
                .narrative("N".repeat(50_001))
                .build();
        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/chronicles")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqNarrative50k1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.narrative").value("A narrativa não pode exceder 50.000 caracteres"));
    }

    @Test
    @DisplayName("Level-up: corpo com nome de 51 caracteres é validado e recusado com 400")
    void shouldEnforceLevelUpValidation() throws Exception {
        Character character = characterRepository.save(Character.builder()
                .user(testUser)
                .name("Herói")
                .currentLevel(1)
                .xp(0)
                .sheet(new CharacterSheet())
                .campaignId(testCampaign.getId())
                .build());

        CharacterRequest req = baseRequestBuilder().name("N".repeat(51)).build();

        mockMvc.perform(post("/api/campaigns/" + testCampaign.getId() + "/characters/" + character.getId() + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("O nome do personagem não pode exceder 50 caracteres"));
    }

    @Test
    @DisplayName("Notas: conteúdo com 10.000 caracteres é aceito (201); 10.001 caracteres e título 201 são recusados com 400")
    void shouldEnforceNoteLimits() throws Exception {
        NoteRequest req10k = NoteRequest.builder()
                .title("Anotação")
                .content("<p>" + "C".repeat(9_990) + "</p>")
                .build();
        mockMvc.perform(post("/api/notes")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req10k)))
                .andExpect(status().isCreated());

        NoteRequest req10kPlus1 = NoteRequest.builder()
                .title("Anotação")
                .content("C".repeat(10_001))
                .build();
        mockMvc.perform(post("/api/notes")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req10kPlus1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.content").value("A anotação não pode exceder 10.000 caracteres"));

        NoteRequest reqTitle201 = NoteRequest.builder()
                .title("T".repeat(201))
                .content("Conteúdo válido")
                .build();
        mockMvc.perform(post("/api/notes")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqTitle201)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.title").value("O título da anotação não pode exceder 200 caracteres"));
    }

    @Test
    @DisplayName("Bestiário: nome 51 caracteres e attributes > 64 KB são recusados com 400")
    void shouldEnforceBestiaryLimits() throws Exception {
        BestiaryRequest reqName51 = BestiaryRequest.builder()
                .name("B".repeat(51))
                .build();
        mockMvc.perform(post("/api/bestiary")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqName51)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("O nome não pode exceder 50 caracteres"));

        BestiaryRequest reqAttrOversized = BestiaryRequest.builder()
                .name("Criatura")
                .attributes(Map.of("data", "A".repeat(70_000)))
                .build();
        mockMvc.perform(post("/api/bestiary")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqAttrOversized)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.attributes").value("Os dados adicionais não podem exceder 64 KB"));
    }

    @Test
    @DisplayName("Contratos: limites em título (50), descrição (300), recompensa (100), moeda (10) e status (20)")
    void shouldEnforceContractLimits() throws Exception {
        ContractRequest reqTitle51 = ContractRequest.builder()
                .campaignId(testCampaign.getId())
                .title("C".repeat(51))
                .build();
        mockMvc.perform(post("/api/contracts")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqTitle51)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.title").value("O título não pode exceder 50 caracteres"));

        ContractRequest reqDesc301 = ContractRequest.builder()
                .campaignId(testCampaign.getId())
                .title("Contrato")
                .description("D".repeat(301))
                .build();
        mockMvc.perform(post("/api/contracts")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqDesc301)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.description").value("A descrição não pode exceder 300 caracteres"));

        ContractRequest reqReward101 = ContractRequest.builder()
                .campaignId(testCampaign.getId())
                .title("Contrato")
                .rewardItem("R".repeat(101))
                .build();
        mockMvc.perform(post("/api/contracts")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqReward101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.rewardItem").value("O item de recompensa não pode exceder 100 caracteres"));

        ContractRequest reqCurrency11 = ContractRequest.builder()
                .campaignId(testCampaign.getId())
                .title("Contrato")
                .currency("C".repeat(11))
                .build();
        mockMvc.perform(post("/api/contracts")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqCurrency11)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.currency").value("A moeda não pode exceder 10 caracteres"));

        ContractRequest reqStatus21 = ContractRequest.builder()
                .campaignId(testCampaign.getId())
                .title("Contrato")
                .status("S".repeat(21))
                .build();
        mockMvc.perform(post("/api/contracts")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqStatus21)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.status").value("O status não pode exceder 20 caracteres"));
    }

    @Test
    @DisplayName("Magias: descrição com 301 caracteres é recusada com 400")
    void shouldEnforceSpellLimits() throws Exception {
        SpellRequest reqDesc301 = SpellRequest.builder()
                .name("Bola de Fogo")
                .description("M".repeat(301))
                .build();

        mockMvc.perform(post("/api/spells")
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqDesc301)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.description").value("A descrição não pode exceder 300 caracteres"));
    }

    @Test
    @DisplayName("Character level-up: corpo com nome de 51 caracteres é recusado com 400; corpo ausente é aceito")
    void shouldValidateCharacterLevelUpLimits() throws Exception {
        Character character = characterRepository.save(Character.builder()
                .name("Guerreiro Nível 1")
                .user(testUser)
                .campaignId(testCampaign.getId())
                .currentLevel(1)
                .xp(0)
                .sheet(CharacterSheet.builder().level(1).xp(0).build())
                .build());

        CharacterRequest invalidReq = CharacterRequest.builder()
                .name("N".repeat(51))
                .build();

        mockMvc.perform(post("/api/characters/{id}/level-up", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("O nome do personagem não pode exceder 50 caracteres"));

        mockMvc.perform(post("/api/characters/{id}/level-up", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, jwtToken))
                .andExpect(status().isOk());
    }
}

