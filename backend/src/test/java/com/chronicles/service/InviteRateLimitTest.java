package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.repository.CampaignRepository;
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
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sem @Transactional de propósito: prova que as linhas de invite_attempts são COMITADAS mesmo quando a
 * requisição termina em 400/409 (Pitfall 1 e 4) e que a 11ª tentativa na janela de 1h responde 429 (D-21).
 */
@SpringBootTest
@AutoConfigureMockMvc
class InviteRateLimitTest {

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
    private String dmToken;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        dm = newUser("ratedm");
        dmToken = "Bearer " + jwtService.generateToken(dm);
        campaign = campaignRepository.save(Campaign.builder()
                .dm(dm)
                .name("Mesa do Limite")
                .inviteCode(UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase())
                .build());
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM invite_attempts WHERE user_id = ?", dm.getId());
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

    private MvcResult invite(String email) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/campaigns/" + campaign.getId() + "/invites")
                        .header(HttpHeaders.AUTHORIZATION, dmToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InviteRequest.builder().email(email).build())))
                .andReturn();
    }

    private long attemptRows() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM invite_attempts WHERE user_id = ?", Long.class, dm.getId());
        return count == null ? 0 : count;
    }

    private void tenMixedAttempts() throws Exception {
        for (int i = 0; i < 4; i++) {
            assertThat(invite("ghost_" + UUID.randomUUID() + "@chronicles.com").getResponse().getStatus())
                    .isNotEqualTo(429);
        }
        for (int i = 0; i < 3; i++) {
            // 400: o Mestre convidando a si mesmo; a tentativa precisa sobreviver ao erro
            assertThat(invite(dm.getEmail()).getResponse().getStatus()).isEqualTo(400);
        }
        for (int i = 0; i < 3; i++) {
            assertThat(invite(newUser("rateinv").getEmail()).getResponse().getStatus()).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("Rate limit: 10 mixed attempts pass, the 11th answers 429 with Retry-After, 10 committed rows remain")
    void shouldLimitToTenInviteAttemptsPerHour() throws Exception {
        tenMixedAttempts();
        assertThat(attemptRows()).isEqualTo(10);

        MvcResult limited = invite(newUser("ratelate").getEmail());

        assertThat(limited.getResponse().getStatus()).isEqualTo(429);
        String retryAfter = limited.getResponse().getHeader(HttpHeaders.RETRY_AFTER);
        assertThat(retryAfter).isNotNull();
        assertThat(Long.parseLong(retryAfter)).isPositive();
        var body = objectMapper.readTree(limited.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(body.get("retryAfterSeconds").asLong()).isPositive();
        assertThat(body.get("detail").asText())
                .isEqualTo("Você atingiu o limite de 10 convites por hora. Tente novamente mais tarde.");

        // as 400 não foram revertidas e a 11ª (recusada) não foi gravada
        assertThat(attemptRows()).isEqualTo(10);
    }

    @Test
    @DisplayName("Rate limit: attempts older than one hour stop counting")
    void shouldForgetAttemptsOlderThanOneHour() throws Exception {
        tenMixedAttempts();
        User next = newUser("ratenext");
        assertThat(invite(next.getEmail()).getResponse().getStatus()).isEqualTo(429);

        jdbcTemplate.update("UPDATE invite_attempts SET created_at = now() - interval '61 minutes' WHERE user_id = ?",
                dm.getId());

        assertThat(invite(next.getEmail()).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("Rate limit: 25 simultaneous attempts commit exactly 10 rows and answer 429 to the other 15")
    void shouldNotLetParallelAttemptsBypassTheLimit() throws Exception {
        List<String> emails = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            emails.add("ghost_" + UUID.randomUUID() + "@chronicles.com");
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (String email : emails) {
                Callable<Integer> call = () -> invite(email).getResponse().getStatus();
                futures.add(pool.submit(call));
            }
            int limited = 0;
            for (Future<Integer> future : futures) {
                if (future.get() == 429) {
                    limited++;
                }
            }
            assertThat(limited).isEqualTo(15);
            assertThat(attemptRows()).isEqualTo(10);
        } finally {
            pool.shutdownNow();
        }
    }
}
