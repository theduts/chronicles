package com.chronicles.controller;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Character;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.AttributeRow;
import com.chronicles.domain.jsonb.CharacterAttributes;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.domain.jsonb.StatPoint;
import com.chronicles.domain.jsonb.StatusPoints;
import com.chronicles.domain.jsonb.Treasure;
import com.chronicles.dto.character.CharacterLiveStatsRequest;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.chronicles.service.CharacterService;
import com.chronicles.service.FileStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CharacterLiveStatsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private FileStorageService fileStorageService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private CharacterRepository characterRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User owner;
    private String ownerToken;

    private User otherUser;
    private String otherToken;

    private User dmUser;
    private String dmToken;

    private User adminUser;
    private String adminToken;

    private Campaign campaign;
    private Character character;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);

        owner = userRepository.save(User.builder()
                .username("owner_" + unique)
                .email("owner_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        ownerToken = "Bearer " + jwtService.generateToken(owner);

        otherUser = userRepository.save(User.builder()
                .username("other_" + unique)
                .email("other_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        otherToken = "Bearer " + jwtService.generateToken(otherUser);

        dmUser = userRepository.save(User.builder()
                .username("dm_" + unique)
                .email("dm_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        dmToken = "Bearer " + jwtService.generateToken(dmUser);

        adminUser = userRepository.save(User.builder()
                .username("admin_" + unique)
                .email("admin_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_ADMIN)
                .isActive(true)
                .build());
        adminToken = "Bearer " + jwtService.generateToken(adminUser);

        campaign = campaignRepository.save(Campaign.builder()
                .name("Campanha " + unique)
                .dm(dmUser)
                .inviteCode("INV-" + unique)
                .build());

        jdbcTemplate.update(
                "INSERT INTO campaign_players (campaign_id, user_id, joined_at) VALUES (?, ?, NOW())",
                campaign.getId(),
                owner.getId()
        );

        CharacterSheet sheet = CharacterSheet.builder()
                .name("Herói " + unique)
                .level(3)
                .attributes(CharacterAttributes.builder()
                        .will(AttributeRow.builder().pontosGastos(10).build())
                        .build())
                .statusPoints(StatusPoints.builder()
                        .vida(StatPoint.builder().valorFinal(25).danoSofrido(0).build())
                        .psi(StatPoint.builder().valorFinal(110).esforcoMental(0).estadoMental("Saudável").build())
                        .heroicos(StatPoint.builder().valorFinal(5).danoSofrido(0).build())
                        .magia(StatPoint.builder().valorFinal(12).magiaExaurida(0).build())
                        .build())
                .treasure(Treasure.builder().ouro(10).prata(20).bronze(30).build())
                .build();

        character = characterRepository.save(Character.builder()
                .name("Herói " + unique)
                .user(owner)
                .campaignId(campaign.getId())
                .currentLevel(3)
                .xp(20)
                .isPendingReview(false)
                .sheet(sheet)
                .build());
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM character_review_tickets WHERE character_id = ?", character.getId());
        jdbcTemplate.update("DELETE FROM characters WHERE user_id IN (?, ?, ?, ?)",
                owner.getId(), otherUser.getId(), dmUser.getId(), adminUser.getId());
        jdbcTemplate.update("DELETE FROM campaign_players WHERE campaign_id = ?", campaign.getId());
        jdbcTemplate.update("DELETE FROM campaigns WHERE id = ?", campaign.getId());
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)",
                owner.getId(), otherUser.getId(), dmUser.getId(), adminUser.getId());
    }

    @Test
    @DisplayName("Regra Daemon: computeMentalStatus classifica todos os estados mentais corretamente")
    void computeMentalStatus_daemonRules() {
        assertThat(CharacterService.computeMentalStatus(0, 0)).isEqualTo("Saudável");
        assertThat(CharacterService.computeMentalStatus(10, 10)).isEqualTo("Saudável");
        assertThat(CharacterService.computeMentalStatus(0, 1)).isEqualTo("Afetado");
        assertThat(CharacterService.computeMentalStatus(0, 25)).isEqualTo("Afetado");
        assertThat(CharacterService.computeMentalStatus(0, 26)).isEqualTo("Instável");
        assertThat(CharacterService.computeMentalStatus(0, 50)).isEqualTo("Instável");
        assertThat(CharacterService.computeMentalStatus(0, 51)).isEqualTo("Degenerado");
        assertThat(CharacterService.computeMentalStatus(0, 75)).isEqualTo("Degenerado");
        assertThat(CharacterService.computeMentalStatus(0, 76)).isEqualTo("Louco");
        assertThat(CharacterService.computeMentalStatus(0, 99)).isEqualTo("Louco");
        assertThat(CharacterService.computeMentalStatus(0, 100)).isEqualTo("Suicida");
        assertThat(CharacterService.computeMentalStatus(0, 150)).isEqualTo("Suicida");
    }

    @Test
    @DisplayName("Dono atualiza todos os campos de edição livre sem abrir ticket de revisão")
    void ownerUpdatesAllLiveStats_persistsWithoutReviewTicket() throws Exception {
        CharacterLiveStatsRequest request = CharacterLiveStatsRequest.builder()
                .vidaDanoSofrido(7)
                .sanidadeGasto(45) // 110 - 45 = 65 -> Instável
                .heroismoGasto(2)
                .magiaGasto(4)
                .feGasto(3)
                .treasureOuro(15)
                .treasurePrata(8)
                .treasureBronze(99)
                .descricaoEfeitos("Visão no escuro 18m e resistência a frio")
                .build();

        mockMvc.perform(patch("/api/characters/{id}/live-stats", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPendingDMReview").value(false))
                .andExpect(jsonPath("$.statusPoints.vida.valorFinal").value(25))
                .andExpect(jsonPath("$.statusPoints.vida.danoSofrido").value(7))
                .andExpect(jsonPath("$.statusPoints.psi.esforcoMental").value(45))
                .andExpect(jsonPath("$.statusPoints.psi.estadoMental").value("Instável"))
                .andExpect(jsonPath("$.statusPoints.heroicos.valorFinal").value(5))
                .andExpect(jsonPath("$.statusPoints.heroicos.danoSofrido").value(2))
                .andExpect(jsonPath("$.statusPoints.magia.valorFinal").value(12))
                .andExpect(jsonPath("$.statusPoints.magia.magiaExaurida").value(4))
                .andExpect(jsonPath("$.statusPoints.fe.feExaurida").value(3))
                .andExpect(jsonPath("$.treasure.ouro").value(15))
                .andExpect(jsonPath("$.treasure.prata").value(8))
                .andExpect(jsonPath("$.treasure.bronze").value(99))
                .andExpect(jsonPath("$.descricaoEfeitos").value("Visão no escuro 18m e resistência a frio"));

        Integer tickets = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM character_review_tickets WHERE character_id = ?",
                Integer.class,
                character.getId()
        );
        assertThat(tickets).isZero();
    }

    @Test
    @DisplayName("Atualização parcial altera somente o campo enviado preservando os demais")
    void partialUpdate_preservesOtherFields() throws Exception {
        CharacterLiveStatsRequest request = CharacterLiveStatsRequest.builder()
                .treasureOuro(42)
                .build();

        mockMvc.perform(patch("/api/characters/{id}/live-stats", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.treasure.ouro").value(42))
                .andExpect(jsonPath("$.treasure.prata").value(20))
                .andExpect(jsonPath("$.treasure.bronze").value(30))
                .andExpect(jsonPath("$.statusPoints.vida.danoSofrido").value(0));
    }

    @Test
    @DisplayName("Valor negativo retorna 400 Bad Request")
    void negativeValue_returnsBadRequest() throws Exception {
        CharacterLiveStatsRequest request = CharacterLiveStatsRequest.builder()
                .vidaDanoSofrido(-3)
                .build();

        mockMvc.perform(patch("/api/characters/{id}/live-stats", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Mestre e outros usuários recebem 403 Forbidden; Admin pode atualizar")
    void authorization_enforcesOwnerOrAdmin() throws Exception {
        CharacterLiveStatsRequest request = CharacterLiveStatsRequest.builder()
                .vidaDanoSofrido(3)
                .build();

        mockMvc.perform(patch("/api/characters/{id}/live-stats", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/characters/{id}/live-stats", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/characters/{id}/live-stats", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusPoints.vida.danoSofrido").value(3));
    }

    @Test
    @DisplayName("Personagem inexistente retorna 404 Not Found")
    void unknownCharacter_returnsNotFound() throws Exception {
        CharacterLiveStatsRequest request = CharacterLiveStatsRequest.builder()
                .vidaDanoSofrido(1)
                .build();

        mockMvc.perform(patch("/api/characters/{id}/live-stats", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Com revisão pendente, espelha alterações em proposedSheet sem alterar isPendingReview")
    void withPendingReview_mirrorsIntoProposedSheet() throws Exception {
        CharacterSheet proposed = CharacterSheet.builder()
                .name(character.getName())
                .level(4)
                .attributes(CharacterAttributes.builder()
                        .will(AttributeRow.builder().pontosGastos(10).build())
                        .build())
                .statusPoints(StatusPoints.builder()
                        .vida(StatPoint.builder().valorFinal(30).danoSofrido(0).build())
                        .build())
                .treasure(Treasure.builder().ouro(10).prata(20).bronze(30).build())
                .build();
        character.setIsPendingReview(true);
        character.setProposedSheet(proposed);
        characterRepository.save(character);

        CharacterLiveStatsRequest request = CharacterLiveStatsRequest.builder()
                .vidaDanoSofrido(9)
                .treasurePrata(55)
                .descricaoEfeitos("Efeito livre em mesa")
                .build();

        mockMvc.perform(patch("/api/characters/{id}/live-stats", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPendingDMReview").value(true))
                .andExpect(jsonPath("$.statusPoints.vida.danoSofrido").value(9))
                .andExpect(jsonPath("$.treasure.prata").value(55))
                .andExpect(jsonPath("$.descricaoEfeitos").value("Efeito livre em mesa"));

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getIsPendingReview()).isTrue();
        assertThat(reloaded.getSheet().getStatusPoints().getVida().getDanoSofrido()).isEqualTo(9);
        assertThat(reloaded.getProposedSheet().getStatusPoints().getVida().getDanoSofrido()).isEqualTo(9);
        assertThat(reloaded.getProposedSheet().getTreasure().getPrata()).isEqualTo(55);
        assertThat(reloaded.getSheet().getDescricaoEfeitos()).isEqualTo("Efeito livre em mesa");
        assertThat(reloaded.getProposedSheet().getDescricaoEfeitos()).isEqualTo("Efeito livre em mesa");
    }

    @Test
    @DisplayName("Regra de slots: normalizeArmorSlot padroniza slots com acento, caixa alta e fallback por nome")
    void normalizeArmorSlot_handlesAliasesAndFallbacks() {
        assertThat(CharacterService.normalizeArmorSlot(java.util.Map.of("slot", "Corpo"))).isEqualTo("torso");
        assertThat(CharacterService.normalizeArmorSlot(java.util.Map.of("slot", "torso"))).isEqualTo("torso");
        assertThat(CharacterService.normalizeArmorSlot(java.util.Map.of("slot", "Cabeça"))).isEqualTo("cabeca");
        assertThat(CharacterService.normalizeArmorSlot(java.util.Map.of("slot", "Escudo"))).isEqualTo("escudo");
        assertThat(CharacterService.normalizeArmorSlot(java.util.Map.of("slot", "Base"))).isEqualTo("base");
        assertThat(CharacterService.normalizeArmorSlot(java.util.Map.of("nome", "Elmo Celada"))).isEqualTo("cabeca");
        assertThat(CharacterService.normalizeArmorSlot(java.util.Map.of("nome", "Escudo Broquel"))).isEqualTo("escudo");
        assertThat(CharacterService.normalizeArmorSlot(java.util.Map.of("nome", "Armadura Laudel"))).isEqualTo("base");
        assertThat(CharacterService.normalizeArmorSlot(java.util.Map.of("nome", "Peitoral de Aço"))).isEqualTo("torso");
    }

    @Test
    @DisplayName("Dono salva itens da mochila sem aprovação, preservando armas ativas e forçando forcarEmItens em armas enviadas")
    void ownerUpdatesBackpackItems_preservesActiveWeaponsAndForcesBackpackFlag() throws Exception {
        java.util.Map<String, Object> activeSword = new java.util.LinkedHashMap<>();
        activeSword.put("id", "wpn-active");
        activeSword.put("item", "Espada Longa");
        activeSword.put("categoria", "armas");

        character.getSheet().setItems(java.util.List.of(activeSword));
        characterRepository.save(character);

        java.util.Map<String, Object> rope = new java.util.LinkedHashMap<>();
        rope.put("id", "bp-rope");
        rope.put("item", "Corda 10m");
        rope.put("categoria", "objetos_comuns");

        // Tentativa de enviar uma arma sem forcarEmItens=true pela rota livre: backend força forcarEmItens=true
        java.util.Map<String, Object> forgedAxe = new java.util.LinkedHashMap<>();
        forgedAxe.put("id", "bp-axe");
        forgedAxe.put("item", "Machado de Guerra");
        forgedAxe.put("categoria", "armas");

        CharacterLiveStatsRequest request = CharacterLiveStatsRequest.builder()
                .backpackItems(java.util.List.of(rope, forgedAxe))
                .build();

        mockMvc.perform(patch("/api/characters/{id}/live-stats", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPendingDMReview").value(false))
                .andExpect(jsonPath("$.items.length()").value(3));

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getSheet().getItems()).hasSize(3);
        @SuppressWarnings("unchecked")
        java.util.List<java.util.Map<String, Object>> persisted = (java.util.List<java.util.Map<String, Object>>) (java.util.List<?>) reloaded.getSheet().getItems();
        assertThat(persisted).anyMatch(m -> "wpn-active".equals(m.get("id")) && !Boolean.TRUE.equals(m.get("forcarEmItens")));
        assertThat(persisted).anyMatch(m -> "bp-rope".equals(m.get("id")));
        assertThat(persisted).anyMatch(m -> "bp-axe".equals(m.get("id")) && Boolean.TRUE.equals(m.get("forcarEmItens")));

        Integer tickets = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM character_review_tickets WHERE character_id = ?",
                Integer.class,
                character.getId()
        );
        assertThat(tickets).isZero();
    }

    @Test
    @DisplayName("Dono veste/desveste armaduras e escudos livremente respeitando 1 item por slot e espelhando em proposedSheet")
    void ownerTogglesArmorEquip_enforcesOnePerSlotAndMirrorsProposedSheet() throws Exception {
        java.util.Map<String, Object> torsoArmor = new java.util.LinkedHashMap<>();
        torsoArmor.put("id", "arm-torso");
        torsoArmor.put("nome", "Cota de Malha");
        torsoArmor.put("slot", "Corpo");
        torsoArmor.put("ip", 4);
        torsoArmor.put("isEquipped", true);

        java.util.Map<String, Object> shield1 = new java.util.LinkedHashMap<>();
        shield1.put("id", "arm-shield-1");
        shield1.put("nome", "Escudo de Madeira, Pequeno");
        shield1.put("slot", "escudo");
        shield1.put("ip", 3);
        shield1.put("isEquipped", true);

        java.util.Map<String, Object> shield2 = new java.util.LinkedHashMap<>();
        shield2.put("id", "arm-shield-2");
        shield2.put("nome", "Escudo de Aço, grande");
        shield2.put("slot", "Escudo");
        shield2.put("ip", 7);
        shield2.put("isEquipped", false);

        character.getSheet().setArmors(java.util.List.of(torsoArmor, shield1, shield2));

        CharacterSheet proposed = CharacterSheet.builder()
                .name(character.getName())
                .level(4)
                .armors(java.util.List.of(
                        new java.util.LinkedHashMap<>(torsoArmor),
                        new java.util.LinkedHashMap<>(shield1),
                        new java.util.LinkedHashMap<>(shield2)
                ))
                .build();
        character.setIsPendingReview(true);
        character.setProposedSheet(proposed);
        characterRepository.save(character);

        // Equipar shield2 deve desequipar shield1 automaticamente e manter torsoArmor equipado
        CharacterLiveStatsRequest equipShield2 = CharacterLiveStatsRequest.builder()
                .armorEquipToggle(CharacterLiveStatsRequest.ArmorEquipToggle.builder()
                        .armorId("arm-shield-2")
                        .equipped(true)
                        .build())
                .build();

        mockMvc.perform(patch("/api/characters/{id}/live-stats", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(equipShield2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPendingDMReview").value(true));

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getSheet().getArmors()).anyMatch(a -> "arm-torso".equals(a.get("id")) && Boolean.TRUE.equals(a.get("isEquipped")));
        assertThat(reloaded.getSheet().getArmors()).anyMatch(a -> "arm-shield-1".equals(a.get("id")) && Boolean.FALSE.equals(a.get("isEquipped")));
        assertThat(reloaded.getSheet().getArmors()).anyMatch(a -> "arm-shield-2".equals(a.get("id")) && Boolean.TRUE.equals(a.get("isEquipped")));

        assertThat(reloaded.getProposedSheet().getArmors()).anyMatch(a -> "arm-shield-1".equals(a.get("id")) && Boolean.FALSE.equals(a.get("isEquipped")));
        assertThat(reloaded.getProposedSheet().getArmors()).anyMatch(a -> "arm-shield-2".equals(a.get("id")) && Boolean.TRUE.equals(a.get("isEquipped")));

        // Armadura inexistente retorna 400 Bad Request
        CharacterLiveStatsRequest unknownArmor = CharacterLiveStatsRequest.builder()
                .armorEquipToggle(CharacterLiveStatsRequest.ArmorEquipToggle.builder()
                        .armorId("arm-inexistente")
                        .equipped(true)
                        .build())
                .build();

        mockMvc.perform(patch("/api/characters/{id}/live-stats", character.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unknownArmor)))
                .andExpect(status().isBadRequest());
    }
}
