package com.chronicles.service;

import com.chronicles.domain.MediaUploadAttempt;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.media.MediaUploadRateLimitService;
import com.chronicles.repository.MediaUploadAttemptRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.chronicles.service.FileStorageService;
import com.chronicles.support.MutableClock;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MediaUploadRateLimitTest {

    private static final Instant START = Instant.parse("2026-11-03T12:00:00Z");

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock mediaTestClock() {
            return new MutableClock(START, ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private FileStorageService fileStorageService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MediaUploadAttemptRepository mediaUploadAttemptRepository;

    @Autowired
    private MediaUploadRateLimitService mediaUploadRateLimitService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MutableClock clock;

    private final List<UUID> createdUserIds = new ArrayList<>();
    private byte[] validPngBytes;

    @BeforeEach
    void setUp() throws Exception {
        clock.setInstant(START);

        BufferedImage img = new BufferedImage(5, 5, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 5, 5);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        validPngBytes = baos.toByteArray();
    }

    @AfterEach
    void tearDown() {
        for (UUID userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM media_upload_attempts WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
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

    private String token(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }

    private long attemptRows(UUID userId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM media_upload_attempts WHERE user_id = ?", Long.class, userId);
        return count == null ? 0 : count;
    }

    @Test
    @DisplayName("30 refused SVG uploads answer 400 and commit 30 attempt rows; the 31st (valid PNG) answers 429 with Retry-After")
    void rejectedAttemptsCount_30SvgsAnswer400_31stAnswers429() throws Exception {
        User user = newUser("svg_user");
        String userToken = token(user);

        byte[] svgBytes = "<svg xmlns=\"http://www.w3.org/2000/svg\"><circle r=\"5\"/></svg>".getBytes(StandardCharsets.UTF_8);

        // 30 rejected attempts (SVG -> 400)
        for (int i = 0; i < 30; i++) {
            MockMultipartFile file = new MockMultipartFile("file", "image.svg", "image/svg+xml", svgBytes);
            mockMvc.perform(multipart("/api/uploads/images")
                            .file(file)
                            .header(HttpHeaders.AUTHORIZATION, userToken))
                    .andExpect(status().isBadRequest());
        }

        assertThat(attemptRows(user.getId())).isEqualTo(30);

        // 31st request: valid PNG -> rejected by rate limit with 429
        MockMultipartFile validFile = new MockMultipartFile("file", "image.png", "image/png", validPngBytes);
        MvcResult result = mockMvc.perform(multipart("/api/uploads/images")
                        .file(validFile)
                        .header(HttpHeaders.AUTHORIZATION, userToken))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.detail").value(MediaUploadRateLimitService.LIMIT_DETAIL))
                .andExpect(jsonPath("$.retryAfterSeconds").isNumber())
                .andReturn();

        String retryAfterHeader = result.getResponse().getHeader(HttpHeaders.RETRY_AFTER);
        assertThat(retryAfterHeader).isNotNull();
        assertThat(Long.parseLong(retryAfterHeader)).isPositive();

        // 31st request did not record a row
        assertThat(attemptRows(user.getId())).isEqualTo(30);
    }

    @Test
    @DisplayName("Upload and from-url share the 30/h limit: 15 uploads + 15 SSRF from-url then 31st answers 429")
    void uploadAndFromUrlShareWindow_15UploadsPlus15FromUrl_31stAnswers429() throws Exception {
        User user = newUser("share_user");
        String userToken = token(user);

        byte[] svgBytes = "<svg></svg>".getBytes(StandardCharsets.UTF_8);

        // 15 multipart uploads
        for (int i = 0; i < 15; i++) {
            MockMultipartFile file = new MockMultipartFile("file", "bad.svg", "image/svg+xml", svgBytes);
            mockMvc.perform(multipart("/api/uploads/images")
                            .file(file)
                            .header(HttpHeaders.AUTHORIZATION, userToken))
                    .andExpect(status().isBadRequest());
        }

        // 15 SSRF from-url requests
        for (int i = 0; i < 15; i++) {
            mockMvc.perform(post("/api/uploads/images/from-url")
                            .header(HttpHeaders.AUTHORIZATION, userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"url": "http://10.0.0.1/evil.png"}
                                    """))
                    .andExpect(status().isBadRequest());
        }

        assertThat(attemptRows(user.getId())).isEqualTo(30);

        // 31st request from-url answers 429
        mockMvc.perform(post("/api/uploads/images/from-url")
                        .header(HttpHeaders.AUTHORIZATION, userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"url": "http://10.0.0.1/evil.png"}
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.detail").value(MediaUploadRateLimitService.LIMIT_DETAIL));

        assertThat(attemptRows(user.getId())).isEqualTo(30);
    }

    @Test
    @DisplayName("Service level: boundary matching, exact 1h cutoff, and advancing clock frees the window")
    void serviceLevel_windowBoundaryAndClockAdvance() {
        User user = newUser("srv_user");
        UUID userId = user.getId();

        // 29 attempts
        for (int i = 0; i < 29; i++) {
            mediaUploadRateLimitService.checkAndRecord(userId);
        }
        assertThat(attemptRows(userId)).isEqualTo(29);

        // 30th attempt succeeds
        mediaUploadRateLimitService.checkAndRecord(userId);
        assertThat(attemptRows(userId)).isEqualTo(30);

        // 31st attempt throws RateLimitedActionException and row count stays 30
        assertThatThrownBy(() -> mediaUploadRateLimitService.checkAndRecord(userId))
                .isInstanceOf(RateLimitedActionException.class)
                .hasMessageContaining(MediaUploadRateLimitService.LIMIT_DETAIL);
        assertThat(attemptRows(userId)).isEqualTo(30);

        // Attempt created exactly 1h before START (created_at = START - 1h) does not count (cutoff is created_at > cutoff)
        jdbcTemplate.update(
                "UPDATE media_upload_attempts SET created_at = ? WHERE id = (SELECT id FROM media_upload_attempts WHERE user_id = ? LIMIT 1)",
                java.sql.Timestamp.from(START.minus(Duration.ofHours(1))),
                userId
        );

        // Now count in window (created_at > START - 1h) is 29, so next call succeeds!
        mediaUploadRateLimitService.checkAndRecord(userId);
        assertThat(attemptRows(userId)).isEqualTo(31);

        // Now advance clock by 1 hour -> all earlier attempts are older than 1h
        clock.advance(Duration.ofHours(1));
        // Next attempt succeeds freely
        mediaUploadRateLimitService.checkAndRecord(userId);
        assertThat(attemptRows(userId)).isEqualTo(32);
    }

    @Test
    @DisplayName("Retry-After precision: oldest attempt at now - 30min 0.4s yields retryAfterSeconds = 1800")
    void retryAfterCalculation_precisionAndFloor() {
        User user = newUser("precision_user");
        UUID userId = user.getId();

        // Oldest attempt created 30min 0.4s ago (Duration.ofMinutes(30).plusMillis(400))
        Instant oldestTime = START.minus(Duration.ofMinutes(30).plusMillis(400));
        mediaUploadAttemptRepository.save(MediaUploadAttempt.builder()
                .userId(userId)
                .createdAt(oldestTime)
                .build());

        // 29 more attempts created 10 minutes ago
        for (int i = 0; i < 29; i++) {
            mediaUploadAttemptRepository.save(MediaUploadAttempt.builder()
                    .userId(userId)
                    .createdAt(START.minus(Duration.ofMinutes(10)))
                    .build());
        }

        assertThat(attemptRows(userId)).isEqualTo(30);

        // 31st check throws RateLimitedActionException
        // Expiry of oldest is oldestTime + 1h = START - 30m 0.4s + 60m = START + 29m 59.6s = 1799.6 seconds remaining
        // secondsCeil(1799.6s) = 1800
        assertThatThrownBy(() -> mediaUploadRateLimitService.checkAndRecord(userId))
                .isInstanceOf(RateLimitedActionException.class)
                .satisfies(ex -> {
                    RateLimitedActionException rle = (RateLimitedActionException) ex;
                    assertThat(rle.getRetryAfterSeconds()).isEqualTo(1800);
                });
    }

    @Test
    @DisplayName("Concurrency: two simultaneous checkAndRecord calls with 29 attempts result in exactly 1 pass and 1 RateLimitedActionException")
    void concurrency_twoThreadsWith29Attempts_exactlyOnePasses() throws Exception {
        User user = newUser("conc_user");
        UUID userId = user.getId();

        for (int i = 0; i < 29; i++) {
            mediaUploadAttemptRepository.save(MediaUploadAttempt.builder()
                    .userId(userId)
                    .createdAt(START)
                    .build());
        }
        assertThat(attemptRows(userId)).isEqualTo(29);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CyclicBarrier barrier = new CyclicBarrier(2);

        Callable<Boolean> task = () -> {
            barrier.await();
            try {
                mediaUploadRateLimitService.checkAndRecord(userId);
                return true;
            } catch (RateLimitedActionException e) {
                return false;
            }
        };

        Future<Boolean> f1 = executor.submit(task);
        Future<Boolean> f2 = executor.submit(task);

        boolean res1 = f1.get();
        boolean res2 = f2.get();
        executor.shutdown();

        // Exactly one passed and one was rate-limited
        assertThat(res1 ^ res2).isTrue();
        assertThat(attemptRows(userId)).isEqualTo(30);
    }
}
