package com.chronicles.scheduler;

import com.chronicles.domain.PasswordResetToken;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.PasswordResetTokenRepository;
import com.chronicles.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Sem {@code @Transactional} (regras 31 e 53 do AGENTS.md): o job commita de verdade e o teste só toca nos próprios dados. */
@SpringBootTest
class PasswordResetTokenCleanupJobTest {

    @Autowired private PasswordResetTokenCleanupJob job;
    @Autowired private PasswordResetTokenRepository tokenRepository;
    @Autowired private UserRepository userRepository;

    private UUID userId;

    @AfterEach
    void cleanUp() {
        if (userId != null) {
            userRepository.deleteById(userId);
        }
    }

    @Test
    @DisplayName("Remove só os tokens vencidos há mais de um dia; os recentes e os ainda válidos ficam")
    void removesOnlyLongExpiredTokens() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        userId = userRepository.saveAndFlush(User.builder()
                .username("clean_" + suffix)
                .email("clean_" + suffix + "@chronicles.com")
                .passwordHash("hash")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build()).getId();

        PasswordResetToken longExpired = save("long-expired", Instant.now().minus(Duration.ofDays(3)));
        PasswordResetToken recentlyExpired = save("recently-expired", Instant.now().minus(Duration.ofMinutes(5)));
        PasswordResetToken valid = save("valid", Instant.now().plus(Duration.ofMinutes(20)));

        job.cleanupExpiredTokens();

        assertThat(tokenRepository.findById(longExpired.getId())).isEmpty();
        assertThat(tokenRepository.findById(recentlyExpired.getId())).isPresent();
        assertThat(tokenRepository.findById(valid.getId())).isPresent();
    }

    private PasswordResetToken save(String hashSeed, Instant expiresAt) {
        String hash = (hashSeed + "-" + UUID.randomUUID()).replace("-", "");
        return tokenRepository.saveAndFlush(PasswordResetToken.builder()
                .userId(userId)
                .tokenHash(hash.substring(0, Math.min(64, hash.length())))
                .expiresAt(expiresAt)
                .createdAt(Instant.now())
                .build());
    }
}
