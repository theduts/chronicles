package com.chronicles.service;

import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.ProcessedImage;
import com.chronicles.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestPropertySource(properties = {
        "media.quota.personal-bytes=2500",
        "media.quota.campaign-bytes=4000"
})
class MediaQuotaConcurrencyTest {

    @Autowired
    private MediaAssetService mediaAssetService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User testUser;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        testUser = userRepository.save(User.builder()
                .username("concurrency_" + unique)
                .email("concurrency_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
    }

    @AfterEach
    void tearDown() {
        if (testUser != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", testUser.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", testUser.getId());
        }
    }

    private ProcessedImage dummyImage(int sizeBytes) {
        return new ProcessedImage(new byte[sizeBytes], "image/png", "png", 10, 10);
    }

    @Test
    @DisplayName("Dois uploads simultâneos competindo pela cota resultam em exatamente 1 sucesso e 1 409 (5 repetições)")
    void concurrentUploads_exactBoundary_oneSuccessOneConflict() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++) {
                // Limpa assets antes de cada rodada
                jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", testUser.getId());

                CountDownLatch startGun = new CountDownLatch(1);
                AtomicInteger successCount = new AtomicInteger(0);
                AtomicInteger conflictCount = new AtomicInteger(0);
                List<Future<Void>> futures = new ArrayList<>();

                for (int i = 0; i < 2; i++) {
                    futures.add(executor.submit(() -> {
                        startGun.await(5, TimeUnit.SECONDS);
                        try {
                            mediaAssetService.reserve(testUser.getId(), null, dummyImage(1500));
                            successCount.incrementAndGet();
                        } catch (ResponseStatusException rse) {
                            if (rse.getStatusCode() == HttpStatus.CONFLICT) {
                                conflictCount.incrementAndGet();
                            } else {
                                throw rse;
                            }
                        }
                        return null;
                    }));
                }

                startGun.countDown();

                for (Future<Void> future : futures) {
                    future.get(10, TimeUnit.SECONDS);
                }

                assertThat(successCount.get())
                        .as("Rodada " + round + ": exatamente um deve ter sucesso")
                        .isEqualTo(1);
                assertThat(conflictCount.get())
                        .as("Rodada " + round + ": exatamente um deve falhar com 409")
                        .isEqualTo(1);
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
