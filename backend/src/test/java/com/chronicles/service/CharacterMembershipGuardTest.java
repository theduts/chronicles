package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignPlayer;
import com.chronicles.domain.CampaignPlayerId;
import com.chronicles.domain.Character;
import com.chronicles.domain.ReviewTicketStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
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
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D-25: a API de personagens recusa campaignId de campanha da qual o usuário não participa,
 * para que um jogador removido ou que saiu não religue o personagem à campanha antiga.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CharacterMembershipGuardTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CampaignRepository campaignRepository;
    @Autowired private CampaignPlayerRepository campaignPlayerRepository;
    @Autowired private CharacterRepository characterRepository;
    @Autowired private CharacterReviewTicketRepository ticketRepository;
    @Autowired private JwtService jwtService;

    private User dm;
    private User member;
    private User outsider;
    private User admin;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        dm = saveUser("dm", Role.ROLE_USER);
        member = saveUser("member", Role.ROLE_USER);
        outsider = saveUser("outsider", Role.ROLE_USER);
        admin = saveUser("admin", Role.ROLE_ADMIN);

        campaign = campaignRepository.save(Campaign.builder()
                .name("Campanha Guard")
                .dm(dm)
                .inviteCode("G" + UUID.randomUUID().toString().replace("-", "").substring(0, 8))
                .build());

        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(campaign.getId(), member.getId()))
                .campaign(campaign)
                .user(member)
                .build());
    }

    private User saveUser(String prefix, Role role) {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.builder()
                .username(prefix + "_" + unique)
                .email(prefix + "_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(role)
                .isActive(true)
                .build());
    }

    private String token(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }

    private String body(String name, UUID campaignId) throws Exception {
        return objectMapper.writeValueAsString(
                CharacterRequest.builder().name(name).campaignId(campaignId).build());
    }

    private String uniqueName() {
        return "Heroi " + UUID.randomUUID().toString().substring(0, 8);
    }

    private Character saveCharacterOf(User owner) {
        return characterRepository.save(Character.builder()
                .user(owner)
                .name(uniqueName())
                .currentLevel(1)
                .xp(0)
                .sheet(CharacterSheet.builder().build())
                .build());
    }

    /** Campanha de um Mestre sem nenhuma relação com os personagens dos testes. */
    private Campaign rogueCampaign() {
        User rogue = saveUser("rogue", Role.ROLE_USER);
        return campaignRepository.save(Campaign.builder()
                .name("Campanha Rogue")
                .dm(rogue)
                .inviteCode("R" + UUID.randomUUID().toString().replace("-", "").substring(0, 8))
                .build());
    }

    private String levelUpBody(String name, UUID campaignId) throws Exception {
        return objectMapper.writeValueAsString(CharacterRequest.builder()
                .name(name)
                .campaignId(campaignId)
                .race("Orc")
                .classKit("Ladino")
                .xp(999)
                .build());
    }

    private void assertUntouched(Character before) {
        Character reloaded = characterRepository.findById(before.getId()).orElseThrow();
        assertThat(reloaded.getCampaignId()).isNull();
        assertThat(reloaded.getCurrentLevel()).isEqualTo(1);
        assertThat(reloaded.getXp()).isZero();
        assertThat(reloaded.getName()).isEqualTo(before.getName());
        assertThat(reloaded.getRace()).isNull();
        assertThat(reloaded.getSheetLastLevel()).isNull();
    }

    @Test
    @DisplayName("POST /api/characters/{id}/level-up: Mestre sem relação não captura personagem sem campanha (CR-01)")
    void levelUp_unrelatedDmOnUnlinkedForeignCharacter_rejectedAndUnchanged() throws Exception {
        Character victim = saveCharacterOf(outsider);
        Campaign rogue = rogueCampaign();

        mockMvc.perform(post("/api/characters/" + victim.getId() + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, token(rogue.getDm()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(levelUpBody("Capturado", rogue.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Este personagem não está atrelado a nenhuma campanha"));

        assertUntouched(victim);
    }

    @Test
    @DisplayName("POST /api/campaigns/{id}/characters/{id}/level-up: Mestre sem relação não captura personagem sem campanha (CR-01)")
    void levelUpViaCampaignRoute_unrelatedDmOnUnlinkedForeignCharacter_rejectedAndUnchanged() throws Exception {
        Character victim = saveCharacterOf(outsider);
        Campaign rogue = rogueCampaign();

        mockMvc.perform(post("/api/campaigns/" + rogue.getId() + "/characters/" + victim.getId() + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, token(rogue.getDm()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(levelUpBody("Capturado", rogue.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Este personagem não está atrelado a nenhuma campanha"));

        assertUntouched(victim);
    }

    @Test
    @DisplayName("POST /api/characters/{id}/level-up: Mestre da campanha do dono também não vincula personagem sem campanha")
    void levelUp_dmOfOwnersCampaignOnUnlinkedCharacter_rejected() throws Exception {
        Character character = saveCharacterOf(member);

        mockMvc.perform(post("/api/characters/" + character.getId() + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, token(dm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(levelUpBody(character.getName(), campaign.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Este personagem não está atrelado a nenhuma campanha"));

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getCampaignId()).isNull();
        assertThat(reloaded.getCurrentLevel()).isEqualTo(1);
    }

    @Test
    @DisplayName("POST /api/characters/{id}/level-up: ROLE_ADMIN também não vincula personagem sem campanha")
    void levelUp_adminOnUnlinkedCharacterWithCampaignId_rejected() throws Exception {
        Character character = saveCharacterOf(outsider);

        mockMvc.perform(post("/api/characters/" + character.getId() + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, token(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(levelUpBody(character.getName(), campaign.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Este personagem não está atrelado a nenhuma campanha"));

        assertThat(characterRepository.findById(character.getId()).orElseThrow().getCampaignId()).isNull();
    }

    @Test
    @DisplayName("Fluxo legítimo: dono vincula por PATCH /campaign, Mestre aprova entrada e evolui o personagem (200, nível 2)")
    void levelUp_afterOwnerLinksAndDmApproves_dmLevelsUp() throws Exception {
        Character character = saveCharacterOf(member);

        mockMvc.perform(patch("/api/characters/" + character.getId() + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"campaignId\":\"" + campaign.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isCampaignEntryPending").value(true));

        mockMvc.perform(post("/api/campaigns/" + campaign.getId() + "/approve-character/" + character.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(dm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isCampaignEntryPending").value(false));

        mockMvc.perform(post("/api/characters/" + character.getId() + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, token(dm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value(2));

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getCurrentLevel()).isEqualTo(2);
        assertThat(reloaded.getCampaignId()).isEqualTo(campaign.getId());
    }

    private Character saveLinkedCharacterOf(User owner, UUID campaignId) {
        return characterRepository.save(Character.builder()
                .user(owner)
                .name(uniqueName())
                .campaignId(campaignId)
                .currentLevel(1)
                .xp(0)
                .sheet(CharacterSheet.builder().build())
                .build());
    }

    @Test
    @DisplayName("POST /api/campaigns/{id}/characters/{id}/level-up: {id} diferente da campanha do personagem responde 400 e nada muda")
    void levelUpViaCampaignRoute_routeCampaignMismatch_rejectedAndUnchanged() throws Exception {
        Campaign otherCampaign = campaignRepository.save(Campaign.builder()
                .name("Outra Campanha")
                .dm(dm)
                .inviteCode("O" + UUID.randomUUID().toString().replace("-", "").substring(0, 8))
                .build());
        Character character = saveLinkedCharacterOf(member, campaign.getId());

        mockMvc.perform(post("/api/campaigns/" + otherCampaign.getId() + "/characters/" + character.getId() + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, token(dm)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Este personagem não pertence a esta campanha"));

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getCurrentLevel()).isEqualTo(1);
        assertThat(reloaded.getCampaignId()).isEqualTo(campaign.getId());
    }

    @Test
    @DisplayName("POST /api/campaigns/{id}/characters/{id}/level-up: Mestre sem relação não evolui personagem vinculado a outra campanha")
    void levelUpViaCampaignRoute_unrelatedDmOnLinkedForeignCharacter_rejectedAndUnchanged() throws Exception {
        Character character = saveLinkedCharacterOf(member, campaign.getId());
        Campaign rogue = rogueCampaign();

        mockMvc.perform(post("/api/campaigns/" + rogue.getId() + "/characters/" + character.getId() + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, token(rogue.getDm()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(levelUpBody("Capturado", rogue.getId())))
                .andExpect(status().isBadRequest());

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getCampaignId()).isEqualTo(campaign.getId());
        assertThat(reloaded.getCurrentLevel()).isEqualTo(1);
        assertThat(reloaded.getName()).isEqualTo(character.getName());
    }

    @Test
    @DisplayName("POST /api/campaigns/{id}/characters/{id}/level-up: {id} certo e Mestre da campanha evolui (200)")
    void levelUpViaCampaignRoute_matchingRoute_ok() throws Exception {
        Character character = saveLinkedCharacterOf(member, campaign.getId());

        mockMvc.perform(post("/api/campaigns/" + campaign.getId() + "/characters/" + character.getId() + "/level-up")
                        .header(HttpHeaders.AUTHORIZATION, token(dm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value(2));
    }

    @Test
    @DisplayName("POST /api/characters: estranho vinculando campanha alheia recebe 403 e nada é criado")
    void create_outsiderForeignCampaign_forbidden() throws Exception {
        String name = uniqueName();

        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, token(outsider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(name, campaign.getId())))
                .andExpect(status().isForbidden());

        assertThat(characterRepository.findAllByUserId(outsider.getId()))
                .noneMatch(c -> name.equals(c.getName()));
    }

    @Test
    @DisplayName("POST /api/characters: jogador inscrito vincula a campanha (201)")
    void create_enrolledPlayer_created() throws Exception {
        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(uniqueName(), campaign.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists());
    }

    @Test
    @DisplayName("POST /api/characters: Mestre da campanha vincula (201)")
    void create_dm_created() throws Exception {
        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, token(dm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(uniqueName(), campaign.getId())))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("POST /api/characters: ROLE_ADMIN vincula (201)")
    void create_admin_created() throws Exception {
        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, token(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(uniqueName(), campaign.getId())))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("POST /api/characters: campaignId nulo não passa pela checagem (201)")
    void create_nullCampaign_created() throws Exception {
        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, token(outsider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(uniqueName(), null)))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("POST /api/characters: campanha inexistente responde 404")
    void create_unknownCampaign_notFound() throws Exception {
        mockMvc.perform(post("/api/characters")
                        .header(HttpHeaders.AUTHORIZATION, token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(uniqueName(), UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("PUT /api/characters/{id}: campanha alheia responde 403 e campaign_id não muda")
    void update_outsiderForeignCampaign_forbiddenAndUnchanged() throws Exception {
        Character character = saveCharacterOf(outsider);

        mockMvc.perform(put("/api/characters/" + character.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(outsider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(character.getName(), campaign.getId())))
                .andExpect(status().isForbidden());

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getCampaignId()).isNull();
    }

    @Test
    @DisplayName("PUT /api/characters/{id}: jogador inscrito vincula a campanha (200)")
    void update_enrolledPlayer_ok() throws Exception {
        Character character = saveCharacterOf(member);

        mockMvc.perform(put("/api/characters/" + character.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(character.getName(), campaign.getId())))
                .andExpect(status().isOk());

        assertThat(characterRepository.findById(character.getId()).orElseThrow().getCampaignId())
                .isEqualTo(campaign.getId());
    }

    @Test
    @DisplayName("POST /api/characters/{id}/submit-review: campanha alheia responde 403, sem ticket e sem pendência")
    void submitReview_outsiderForeignCampaign_forbiddenNoTicket() throws Exception {
        Character character = saveCharacterOf(outsider);

        mockMvc.perform(post("/api/characters/" + character.getId() + "/submit-review")
                        .header(HttpHeaders.AUTHORIZATION, token(outsider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(character.getName(), campaign.getId())))
                .andExpect(status().isForbidden());

        assertThat(ticketRepository.findByCharacterIdAndStatus(character.getId(), ReviewTicketStatus.PENDING))
                .isEmpty();
        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getIsPendingReview()).isFalse();
        assertThat(reloaded.getCampaignId()).isNull();
    }

    @Test
    @DisplayName("Jogador removido (sem linha em campaign_players) não religa o personagem à campanha antiga")
    void removedPlayer_cannotRelinkOldCampaign() throws Exception {
        Character character = saveCharacterOf(member);
        campaignPlayerRepository.deleteById(new CampaignPlayerId(campaign.getId(), member.getId()));
        campaignPlayerRepository.flush();

        mockMvc.perform(put("/api/characters/" + character.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(character.getName(), campaign.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PUT /api/characters/{id}: jogador não-DM não pode editar diretamente ficha já vinculada (403); desvínculo livre via PATCH /campaign")
    void update_linkedCharacterByPlayer_forbiddenAndUnlinkViaPatchSucceeds() throws Exception {
        Character character = saveLinkedCharacterOf(member, campaign.getId());
        character.setIsPendingReview(true);
        character.setProposedSheet(CharacterSheet.builder().build());
        characterRepository.save(character);

        mockMvc.perform(put("/api/characters/" + character.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(character.getName(), null)))
                .andExpect(status().isForbidden());

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getCampaignId()).isEqualTo(campaign.getId());
        assertThat(reloaded.getIsPendingReview()).isTrue();

        // Desvincular via PATCH /campaign é sempre livre e limpa a revisão pendente
        mockMvc.perform(patch("/api/characters/" + character.getId() + "/campaign")
                        .header(HttpHeaders.AUTHORIZATION, token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"campaignId\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId").doesNotExist())
                .andExpect(jsonPath("$.isPendingDMReview").value(false));
    }

    @Test
    @DisplayName("POST /api/characters/{id}/submit-review: personagem sem campanha responde 400 e não abre análise (WR-07)")
    void submitReview_withoutCampaign_badRequest() throws Exception {
        Character character = saveCharacterOf(member);

        mockMvc.perform(post("/api/characters/" + character.getId() + "/submit-review")
                        .header(HttpHeaders.AUTHORIZATION, token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(character.getName(), null)))
                .andExpect(status().isBadRequest());

        Character reloaded = characterRepository.findById(character.getId()).orElseThrow();
        assertThat(reloaded.getIsPendingReview()).isNotEqualTo(true);
        assertThat(reloaded.getProposedSheet()).isNull();
    }

    @Test
    @DisplayName("PUT /api/characters/{id}: ROLE_ADMIN com campanha inexistente recebe 404, não 500 (WR-07)")
    void update_adminUnknownCampaign_notFound() throws Exception {
        Character character = saveCharacterOf(member);

        mockMvc.perform(put("/api/characters/" + character.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(character.getName(), UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }
}
