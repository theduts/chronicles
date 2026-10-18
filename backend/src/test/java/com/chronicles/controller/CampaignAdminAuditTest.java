package com.chronicles.controller;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignInvite;
import com.chronicles.domain.CampaignInviteStatus;
import com.chronicles.domain.CampaignPlayer;
import com.chronicles.domain.CampaignPlayerId;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.campaign.CampaignRequest;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class CampaignAdminAuditTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CampaignRepository campaignRepository;
    @Autowired private CampaignPlayerRepository campaignPlayerRepository;
    @Autowired private CampaignInviteRepository campaignInviteRepository;
    @Autowired private JwtService jwtService;

    private User admin;
    private String adminToken;
    private User dm;
    private String dmToken;
    private User player;
    private User outsider;
    private String outsiderToken;
    private UUID campaignId;

    private User newUser(String prefix, String unique, Role role) {
        return userRepository.save(User.builder()
                .username(prefix + "_" + unique)
                .email(prefix + "_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(role)
                .isActive(true)
                .build());
    }

    @BeforeEach
    void setUp() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        admin = newUser("adm", unique, Role.ROLE_ADMIN);
        adminToken = "Bearer " + jwtService.generateToken(admin);
        dm = newUser("dm", unique, Role.ROLE_USER);
        dmToken = "Bearer " + jwtService.generateToken(dm);
        player = newUser("pl", unique, Role.ROLE_USER);
        outsider = newUser("out", unique, Role.ROLE_USER);
        outsiderToken = "Bearer " + jwtService.generateToken(outsider);

        campaignId = createCampaign(dmToken);
        enroll(campaignId, player);
    }

    private UUID createCampaign(String token) throws Exception {
        String body = mockMvc.perform(post("/api/campaigns")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                CampaignRequest.builder().name("Arton").subtitulo("s").universo("u").build())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("id").asText());
    }

    private void enroll(UUID campaign, User user) {
        Campaign c = campaignRepository.findById(campaign).orElseThrow();
        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(campaign, user.getId()))
                .campaign(c)
                .user(user)
                .build());
    }

    private void invite(String token, UUID campaign, String email, int expectedStatus) throws Exception {
        mockMvc.perform(post("/api/campaigns/" + campaign + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InviteRequest.builder().email(email).build())))
                .andExpect(status().is(expectedStatus));
    }

    private int countLines(CapturedOutput output, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.MULTILINE).matcher(output.getOut());
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    private int auditLines(CapturedOutput output) {
        return countLines(output, "\\[ADMIN-AUDIT\\] action=");
    }

    @Test
    @DisplayName("Audit: admin invite to an existing e-mail logs INVITE with the invitee id in fixed key order")
    void adminInviteLogsInvite(CapturedOutput output) throws Exception {
        invite(adminToken, campaignId, outsider.getEmail(), 200);

        String expected = "[ADMIN-AUDIT] action=INVITE adminId=" + admin.getId()
                + " campaignId=" + campaignId + " targetUserId=" + outsider.getId();
        assertThat(output.getOut()).contains(expected);
        assertThat(auditLines(output)).isEqualTo(1);
        assertThat(output.getOut()).doesNotContain(outsider.getEmail());
    }

    @Test
    @DisplayName("Audit: admin invite to an unknown e-mail logs targetUserId=none and never the e-mail")
    void adminInviteUnknownEmailLogsNone(CapturedOutput output) throws Exception {
        String ghost = "ghost-" + UUID.randomUUID() + "@example.com";

        invite(adminToken, campaignId, ghost, 200);

        assertThat(output.getOut()).contains("[ADMIN-AUDIT] action=INVITE adminId=" + admin.getId()
                + " campaignId=" + campaignId + " targetUserId=none");
        assertThat(output.getOut()).doesNotContain(ghost);
        assertThat(output.getAll()).doesNotContain(ghost);
    }

    @Test
    @DisplayName("Audit: admin cancels a pending invite and logs CANCEL_INVITE with the invitee id")
    void adminCancelInviteLogs(CapturedOutput output) throws Exception {
        CampaignInvite invite = campaignInviteRepository.save(CampaignInvite.builder()
                .campaign(campaignRepository.findById(campaignId).orElseThrow())
                .invitee(outsider)
                .invitedBy(dm)
                .status(CampaignInviteStatus.PENDING)
                .createdAt(Instant.now())
                .build());

        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/invites/" + invite.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        assertThat(output.getOut()).contains("[ADMIN-AUDIT] action=CANCEL_INVITE adminId=" + admin.getId()
                + " campaignId=" + campaignId + " targetUserId=" + outsider.getId());
        assertThat(auditLines(output)).isEqualTo(1);
    }

    @Test
    @DisplayName("Audit: admin removes players and regenerates the code; each repeated call logs its own line")
    void adminRemoveAndRegenerateLog(CapturedOutput output) throws Exception {
        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + player.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());
        assertThat(output.getOut()).contains("[ADMIN-AUDIT] action=REMOVE_PLAYER adminId=" + admin.getId()
                + " campaignId=" + campaignId + " targetUserId=" + player.getId());

        enroll(campaignId, outsider);
        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + outsider.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());
        assertThat(countLines(output, "\\[ADMIN-AUDIT\\] action=REMOVE_PLAYER ")).isEqualTo(2);

        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invite-code/regenerate")
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invite-code/regenerate")
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk());

        assertThat(countLines(output, "\\[ADMIN-AUDIT\\] action=REGENERATE_CODE adminId=" + admin.getId()
                + " campaignId=" + campaignId + " targetUserId=none$")).isEqualTo(2);
        assertThat(auditLines(output)).isEqualTo(4);
    }

    @Test
    @DisplayName("Audit: the DM acting on their own campaign produces no audit line")
    void dmActionsAreNotAudited(CapturedOutput output) throws Exception {
        invite(dmToken, campaignId, outsider.getEmail(), 200);
        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invite-code/regenerate")
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + player.getId())
                        .header(HttpHeaders.AUTHORIZATION, dmToken))
                .andExpect(status().isNoContent());

        assertThat(auditLines(output)).isZero();
    }

    @Test
    @DisplayName("Audit: an admin acting on a campaign where the admin is the DM produces no audit line")
    void adminOnOwnCampaignIsNotAudited(CapturedOutput output) throws Exception {
        UUID ownCampaign = createCampaign(adminToken);
        enroll(ownCampaign, player);

        invite(adminToken, ownCampaign, outsider.getEmail(), 200);
        mockMvc.perform(post("/api/campaigns/" + ownCampaign + "/invite-code/regenerate")
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/campaigns/" + ownCampaign + "/players/" + player.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());

        assertThat(auditLines(output)).isZero();
    }

    @Test
    @DisplayName("Audit: a plain user outsider gets 403 on invite, cancel, remove and regenerate")
    void outsiderIsForbidden(CapturedOutput output) throws Exception {
        invite(outsiderToken, campaignId, player.getEmail(), 403);
        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/invites/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, outsiderToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/campaigns/" + campaignId + "/players/" + player.getId())
                        .header(HttpHeaders.AUTHORIZATION, outsiderToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/campaigns/" + campaignId + "/invite-code/regenerate")
                        .header(HttpHeaders.AUTHORIZATION, outsiderToken))
                .andExpect(status().isForbidden());

        assertThat(auditLines(output)).isZero();
    }
}
