package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.campaign.AddPlayerRequest;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Sem @Transactional de propósito (Pitfall 1): prova que o bloqueio do /join é COMITADO
 * mesmo quando a requisição que o provocou termina em erro, e que a chave é o userId (D-18).
 */
@SpringBootTest
@AutoConfigureMockMvc
class JoinRateLimitPersistenceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<UUID> createdUserIds = new ArrayList<>();
    private User dm;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        dm = newUser("joindm");
        campaign = campaignRepository.save(Campaign.builder()
                .dm(dm)
                .name("Mesa do Bloqueio")
                .inviteCode(UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase())
                .build());
    }

    @AfterEach
    void tearDown() {
        for (UUID id : createdUserIds) {
            jdbcTemplate.update("DELETE FROM join_attempts WHERE user_id = ?", id);
        }
        jdbcTemplate.update("DELETE FROM campaign_invites WHERE campaign_id = ?", campaign.getId());
        jdbcTemplate.update("DELETE FROM campaign_players WHERE campaign_id = ?", campaign.getId());
        jdbcTemplate.update("DELETE FROM campaigns WHERE id = ?", campaign.getId());
        for (UUID id : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    private User newUser(String prefix) {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .username(prefix + "_" + unique)
                .email(prefix + "_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        createdUserIds.add(user.getId());
        return user;
    }

    private MvcResult join(User user, String code) throws Exception {
        return mockMvc.perform(post("/api/campaigns/join")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.generateToken(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(AddPlayerRequest.builder().inviteCode(code).build())))
                .andReturn();
    }

    private Integer attemptCount(User user) {
        List<Integer> rows = jdbcTemplate.queryForList(
                "SELECT attempt_count FROM join_attempts WHERE user_id = ?", Integer.class, user.getId());
        return rows.isEmpty() ? null : rows.get(0);
    }

    private boolean hasBlockedUntil(User user) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM join_attempts WHERE user_id = ? AND blocked_until IS NOT NULL",
                Integer.class, user.getId());
        return count != null && count > 0;
    }

    @Test
    @DisplayName("3 invalid codes: 404, 404, 429 with the block committed; a 4th call with a valid code is still 429")
    void shouldPersistBlockAfterThirdInvalidCode() throws Exception {
        User guesser = newUser("guesser");

        assertThat(join(guesser, "BADCODE01").getResponse().getStatus()).isEqualTo(404);
        assertThat(join(guesser, "BADCODE02").getResponse().getStatus()).isEqualTo(404);
        MvcResult third = join(guesser, "BADCODE03");

        assertThat(third.getResponse().getStatus()).isEqualTo(429);
        String retryAfter = third.getResponse().getHeader(HttpHeaders.RETRY_AFTER);
        assertThat(retryAfter).isNotNull();
        assertThat(Long.parseLong(retryAfter)).isPositive();
        JsonNode body = objectMapper.readTree(third.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(body.get("retryAfterSeconds").asLong()).isPositive();
        assertThat(body.get("detail").asText()).isEqualTo(JoinRateLimitService.BLOCK_DETAIL);

        // comitado de fato: sem @Transactional no teste, o SELECT enxerga o que a requisição gravou
        assertThat(attemptCount(guesser)).isEqualTo(3);
        assertThat(hasBlockedUntil(guesser)).isTrue();

        MvcResult withValidCode = join(guesser, campaign.getInviteCode());

        assertThat(withValidCode.getResponse().getStatus()).isEqualTo(429);
        assertThat(attemptCount(guesser)).isEqualTo(3);
    }

    @Test
    @DisplayName("a successful join clears the counter of the user")
    void shouldClearCounterOnSuccessfulJoin() throws Exception {
        User player = newUser("clearer");

        assertThat(join(player, "BADCODE01").getResponse().getStatus()).isEqualTo(404);
        assertThat(join(player, "BADCODE02").getResponse().getStatus()).isEqualTo(404);
        assertThat(attemptCount(player)).isEqualTo(2);

        assertThat(join(player, campaign.getInviteCode()).getResponse().getStatus()).isEqualTo(200);

        assertThat(attemptCount(player)).isNull();
    }

    @Test
    @DisplayName("the block is per user id: another user is not affected and can join")
    void shouldNotBlockOtherUsers() throws Exception {
        User blocked = newUser("blocked");
        User bystander = newUser("bystander");

        join(blocked, "BADCODE01");
        join(blocked, "BADCODE02");
        assertThat(join(blocked, "BADCODE03").getResponse().getStatus()).isEqualTo(429);

        assertThat(join(bystander, campaign.getInviteCode()).getResponse().getStatus()).isEqualTo(200);
        assertThat(attemptCount(bystander)).isNull();
    }

    @Test
    @DisplayName("only the 404 counts: blank code (400) and the DM joining their own campaign (400) leave no counter")
    void shouldCountOnlyInvalidCodes() throws Exception {
        User player = newUser("blanker");

        for (int i = 0; i < 4; i++) {
            assertThat(join(player, "   ").getResponse().getStatus()).isEqualTo(400);
        }
        for (int i = 0; i < 4; i++) {
            assertThat(join(dm, campaign.getInviteCode()).getResponse().getStatus()).isEqualTo(400);
        }

        assertThat(attemptCount(player)).isNull();
        assertThat(attemptCount(dm)).isNull();
    }

    @Test
    @DisplayName("IN-05: a code over 20 characters is a 400 before the limiter and leaves no counter")
    void shouldRejectOversizedCodeWithoutCounting() throws Exception {
        User player = newUser("longcode");

        MvcResult result = join(player, "A".repeat(21));

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(attemptCount(player)).isNull();
    }

    @Test
    @DisplayName("already a member (409) does not count")
    void shouldNotCountConflict() throws Exception {
        User player = newUser("member");
        assertThat(join(player, campaign.getInviteCode()).getResponse().getStatus()).isEqualTo(200);

        for (int i = 0; i < 4; i++) {
            assertThat(join(player, campaign.getInviteCode()).getResponse().getStatus()).isEqualTo(409);
        }

        assertThat(attemptCount(player)).isNull();
    }
}
