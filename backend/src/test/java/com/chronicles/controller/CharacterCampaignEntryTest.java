package com.chronicles.controller;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignPlayer;
import com.chronicles.domain.CampaignPlayerId;
import com.chronicles.domain.Character;
import com.chronicles.domain.CharacterCampaignBaselineId;
import com.chronicles.domain.CharacterReviewTicket;
import com.chronicles.domain.EntryIntegrityStatus;
import com.chronicles.domain.ReviewTicketStatus;
import com.chronicles.domain.ReviewTicketType;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.AttributeRow;
import com.chronicles.domain.jsonb.CharacterAttributes;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.domain.jsonb.Treasure;
import com.chronicles.dto.character.CharacterCampaignLinkRequest;
import com.chronicles.dto.character.CharacterLiveStatsRequest;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.dto.review.ReviewDecisionRequest;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterCampaignBaselineRepository;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.CharacterReviewTicketRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CharacterCampaignEntryTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CampaignRepository campaignRepository;
    @Autowired private CampaignPlayerRepository campaignPlayerRepository;
    @Autowired private CharacterRepository characterRepository;
    @Autowired private CharacterReviewTicketRepository ticketRepository;
    @Autowired private CharacterCampaignBaselineRepository baselineRepository;
    @Autowired private JwtService jwtService;

    private User dm;
    private User player;
    private User otherPlayer;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        dm = saveUser("dm_" + unique, Role.ROLE_USER);
        player = saveUser("pl_" + unique, Role.ROLE_USER);
        otherPlayer = saveUser("other_" + unique, Role.ROLE_USER);

        campaign = campaignRepository.save(Campaign.builder()
                .name("Arton Entry " + unique)
                .dm(dm)
                .inviteCode("ENT" + unique.toUpperCase())
                .isActive(true)
                .build());

        enroll(player);
        enroll(otherPlayer);
    }

    private User saveUser(String prefix, Role role) {
        return userRepository.save(User.builder()
                .username(prefix)
                .email(prefix + "@chronicles.com")
                .passwordHash("hashed")
                .role(role)
                .isActive(true)
                .build());
    }

    private void enroll(User u) {
        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(campaign.getId(), u.getId()))
                .campaign(campaign)
                .user(u)
                .build());
    }

    private String bearer(User u) {
        return "Bearer " + jwtService.generateToken(u);
    }

    private CharacterRequest sampleRequest(String name, UUID campaignId, int force, int level, int xp) {
        return CharacterRequest.builder()
                .name(name)
                .race("Humano")
                .classKit("Guerreiro")
                .level(level)
                .xp(xp)
                .campaignId(campaignId)
                .attributes(CharacterAttributes.builder()
                        .forAttr(AttributeRow.builder().natural(force).pontosGastos(force - 10).build())
                        .con(AttributeRow.builder().natural(12).pontosGastos(2).build())
                        .build())
                .treasure(Treasure.builder().ouro(10).prata(0).bronze(0).build())
                .build();
    }

    private String linkBody(UUID campaignId) throws Exception {
        return objectMapper.writeValueAsString(new CharacterCampaignLinkRequest(campaignId));
    }

    @Test
    @DisplayName("Ficha sem campanha: PUT edita livremente sem abrir ticket; submit-review retorna 400")
    void unlinkedCharacter_freePutWithoutTicket_andSubmitReviewBadRequest() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Lobo Livre", null, 12, 1, 0))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isPendingDMReview").value(false))
                .andExpect(jsonPath("$.isCampaignEntryPending").value(false))
                .andReturn();

        UUID charId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());

        mockMvc.perform(put("/api/characters/" + charId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Lobo Livre", null, 16, 2, 10))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributes.for.natural").value(16))
                .andExpect(jsonPath("$.level").value(2))
                .andExpect(jsonPath("$.isPendingDMReview").value(false));

        assertThat(ticketRepository.findByCharacterIdAndStatus(charId, ReviewTicketStatus.PENDING)).isEmpty();

        mockMvc.perform(post("/api/characters/" + charId + "/submit-review")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Lobo Livre", null, 18, 2, 10))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Criação já vinculada por jogador abre entrada pendente (ENTRY / FIRST_ENTRY) e não entra aprovada")
    void createLinkedByPlayer_opensPendingEntryTicket() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Aldric", campaign.getId(), 13, 1, 0))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.campaignId").value(campaign.getId().toString()))
                .andExpect(jsonPath("$.isPendingDMReview").value(true))
                .andExpect(jsonPath("$.isCampaignEntryPending").value(true))
                .andReturn();

        UUID charId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());

        List<CharacterReviewTicket> pending = ticketRepository.findByCharacterIdAndStatus(charId, ReviewTicketStatus.PENDING);
        assertThat(pending).hasSize(1);
        assertThat(pending.get(0).getTicketType()).isEqualTo(ReviewTicketType.ENTRY);
        assertThat(pending.get(0).getEntryIntegrity()).isEqualTo(EntryIntegrityStatus.FIRST_ENTRY);

        // Outro jogador da mesma campanha não pode visualizar a ficha pendente de entrada
        mockMvc.perform(get("/api/characters/" + charId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherPlayer)))
                .andExpect(status().isForbidden());

        // DM vê o ticket ENTRY com integridade FIRST_ENTRY
        mockMvc.perform(get("/api/campaigns/" + campaign.getId() + "/review-tickets")
                        .header(HttpHeaders.AUTHORIZATION, bearer(dm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].ticketType").value("ENTRY"))
                .andExpect(jsonPath("$[0].entryIntegrity").value("FIRST_ENTRY"))
                .andExpect(jsonPath("$[0].changes.name.new").value("Aldric"));

        // Enquanto entrada pendente, submit-review, live-stats e PUT são bloqueados
        mockMvc.perform(post("/api/characters/" + charId + "/submit-review")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Aldric", campaign.getId(), 15, 1, 0))))
                .andExpect(status().isConflict());

        mockMvc.perform(patch("/api/characters/" + charId + "/live-stats")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CharacterLiveStatsRequest.builder().treasureOuro(500).build())))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/characters/" + charId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Aldric", campaign.getId(), 15, 1, 0))))
                .andExpect(status().isForbidden());

        // Recusa do Mestre devolve ficha para campaignId = null
        mockMvc.perform(post("/api/campaigns/" + campaign.getId() + "/reject-character/" + charId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(dm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReviewDecisionRequest("Ajuste os atributos"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId").doesNotExist())
                .andExpect(jsonPath("$.isPendingDMReview").value(false))
                .andExpect(jsonPath("$.isCampaignEntryPending").value(false));
    }

    @Test
    @DisplayName("Ciclo anti-trapaça: FIRST_ENTRY -> aprovação -> saída -> UNCHANGED_REENTRY -> edição fora -> MODIFIED_REENTRY")
    void fullAntiCheatReentryCycle() throws Exception {
        // 1. Cria ficha livre
        MvcResult created = mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Varek", null, 12, 1, 0))))
                .andExpect(status().isCreated())
                .andReturn();
        UUID charId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());

        // 2. Solicita entrada -> FIRST_ENTRY
        mockMvc.perform(patch("/api/characters/" + charId + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(campaign.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPendingDMReview").value(true))
                .andExpect(jsonPath("$.isCampaignEntryPending").value(true));

        assertThat(ticketRepository.findByCharacterIdAndStatus(charId, ReviewTicketStatus.PENDING).get(0).getEntryIntegrity())
                .isEqualTo(EntryIntegrityStatus.FIRST_ENTRY);

        // 3. Mestre aprova entrada -> baseline gravado
        mockMvc.perform(post("/api/campaigns/" + campaign.getId() + "/approve-character/" + charId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(dm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPendingDMReview").value(false))
                .andExpect(jsonPath("$.isCampaignEntryPending").value(false));

        assertThat(baselineRepository.findById(new CharacterCampaignBaselineId(charId, campaign.getId()))).isPresent();

        // Tentativa de PUT direto na ficha vinculada por jogador -> 403
        mockMvc.perform(put("/api/characters/" + charId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Varek", campaign.getId(), 18, 1, 0))))
                .andExpect(status().isForbidden());

        // 4. Jogador desvincula -> volta a ser livre
        mockMvc.perform(patch("/api/characters/" + charId + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId").doesNotExist())
                .andExpect(jsonPath("$.isPendingDMReview").value(false));

        // 5. Reingresso SEM alterações -> UNCHANGED_REENTRY
        mockMvc.perform(patch("/api/characters/" + charId + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(campaign.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isCampaignEntryPending").value(true));

        assertThat(ticketRepository.findByCharacterIdAndStatus(charId, ReviewTicketStatus.PENDING).get(0).getEntryIntegrity())
                .isEqualTo(EntryIntegrityStatus.UNCHANGED_REENTRY);

        // 6. Jogador cancela o pedido de entrada (desvincula), altera atributos fora da mesa e pede entrada novamente -> MODIFIED_REENTRY
        mockMvc.perform(patch("/api/characters/" + charId + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId").doesNotExist());

        mockMvc.perform(put("/api/characters/" + charId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Varek", null, 18, 1, 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributes.for.natural").value(18));

        mockMvc.perform(patch("/api/characters/" + charId + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(campaign.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isCampaignEntryPending").value(true));

        assertThat(ticketRepository.findByCharacterIdAndStatus(charId, ReviewTicketStatus.PENDING).get(0).getEntryIntegrity())
                .isEqualTo(EntryIntegrityStatus.MODIFIED_REENTRY);

        // 7. Mestre aprova a nova entrada, depois evolui nível -> baseline atualizado -> sair e voltar dá UNCHANGED_REENTRY
        mockMvc.perform(post("/api/campaigns/" + campaign.getId() + "/approve-character/" + charId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(dm)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/characters/" + charId + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, bearer(dm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value(2));

        mockMvc.perform(patch("/api/characters/" + charId + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(null)))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/characters/" + charId + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(campaign.getId())))
                .andExpect(status().isOk());

        assertThat(ticketRepository.findByCharacterIdAndStatus(charId, ReviewTicketStatus.PENDING).get(0).getEntryIntegrity())
                .isEqualTo(EntryIntegrityStatus.UNCHANGED_REENTRY);
    }

    @Test
    @DisplayName("Saída com revisão EDIT pendente descarta proposedSheet e salva baseline a partir do sheet aprovado")
    void detachWithPendingEditReview_savesBaselineFromApprovedSheet() throws Exception {
        Character character = characterRepository.save(Character.builder()
                .user(player)
                .campaignId(campaign.getId())
                .name("Lyra")
                .race("Elfo")
                .classKit("Mago")
                .currentLevel(1)
                .xp(0)
                .sheet(CharacterSheet.builder()
                        .attributes(CharacterAttributes.builder()
                                .forAttr(AttributeRow.builder().natural(10).build())
                                .build())
                        .build())
                .build());

        // Envia revisão EDIT propondo FOR = 18
        mockMvc.perform(post("/api/characters/" + character.getId() + "/submit-review")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Lyra", campaign.getId(), 18, 1, 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPendingDMReview").value(true));

        // Jogador desvincula sem esperar o Mestre
        mockMvc.perform(patch("/api/characters/" + character.getId() + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId").doesNotExist())
                .andExpect(jsonPath("$.isPendingDMReview").value(false));

        Character detached = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(detached.getProposedSheet()).isNull();
        assertThat(detached.getSheet().getAttributes().getForAttr().getNatural()).isEqualTo(10);

        List<CharacterReviewTicket> tickets = ticketRepository.findAllByPlayerIdOrderByCreatedAtDesc(player.getId());
        assertThat(tickets).hasSize(1);
        assertThat(tickets.get(0).getStatus()).isEqualTo(ReviewTicketStatus.REJECTED);

        // Ao reingressar sem alterar nada, o hash bate com o sheet aprovado (FOR = 10) -> UNCHANGED_REENTRY
        mockMvc.perform(patch("/api/characters/" + character.getId() + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(campaign.getId())))
                .andExpect(status().isOk());

        assertThat(ticketRepository.findByCharacterIdAndStatus(character.getId(), ReviewTicketStatus.PENDING).get(0).getEntryIntegrity())
                .isEqualTo(EntryIntegrityStatus.UNCHANGED_REENTRY);
    }

    @Test
    @DisplayName("DM vinculando e editando própria ficha na própria campanha entra auto-aprovado sem deadlock")
    void dmOwnCharacter_inOwnCampaign_autoApprovedWithoutDeadlock() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, bearer(dm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Mestre Avatar", campaign.getId(), 14, 1, 0))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.campaignId").value(campaign.getId().toString()))
                .andExpect(jsonPath("$.isPendingDMReview").value(false))
                .andExpect(jsonPath("$.isCampaignEntryPending").value(false))
                .andReturn();

        UUID charId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());
        assertThat(ticketRepository.findByCharacterIdAndStatus(charId, ReviewTicketStatus.PENDING)).isEmpty();
        assertThat(baselineRepository.findById(new CharacterCampaignBaselineId(charId, campaign.getId()))).isPresent();

        // DM edita diretamente via PUT sem bloqueio
        mockMvc.perform(put("/api/characters/" + charId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(dm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest("Mestre Avatar", campaign.getId(), 16, 2, 10))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributes.for.natural").value(16))
                .andExpect(jsonPath("$.isPendingDMReview").value(false));

        // DM desvincula e revincula via PATCH -> entra auto-aprovado novamente
        mockMvc.perform(patch("/api/characters/" + charId + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(dm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId").doesNotExist());

        mockMvc.perform(patch("/api/characters/" + charId + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, bearer(dm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(campaign.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPendingDMReview").value(false))
                .andExpect(jsonPath("$.isCampaignEntryPending").value(false));
    }
}
