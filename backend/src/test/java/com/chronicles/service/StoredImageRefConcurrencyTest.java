package com.chronicles.service;

import com.chronicles.domain.Character;
import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.character.PortraitRequest;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.MediaAssetRepository;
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
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

@SpringBootTest
@AutoConfigureMockMvc
class StoredImageRefConcurrencyTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private FileStorageService fileStorageService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CharacterRepository characterRepository;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User owner;
    private String token;
    private Character charA;
    private Character charB;

    @BeforeEach
    void setUp() {
        String u = UUID.randomUUID().toString().substring(0, 8);
        owner = userRepository.save(User.builder()
                .username("racer_" + u)
                .email("racer_" + u + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        token = "Bearer " + jwtService.generateToken(owner);

        charA = characterRepository.save(Character.builder()
                .name("Herói A " + u)
                .user(owner)
                .currentLevel(1)
                .xp(0)
                .isPendingReview(false)
                .sheet(new CharacterSheet())
                .build());

        charB = characterRepository.save(Character.builder()
                .name("Herói B " + u)
                .user(owner)
                .currentLevel(1)
                .xp(0)
                .isPendingReview(false)
                .sheet(new CharacterSheet())
                .build());
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM character_review_tickets WHERE character_id IN (?, ?)", charA.getId(), charB.getId());
        jdbcTemplate.update("DELETE FROM characters WHERE user_id = ?", owner.getId());
        jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", owner.getId());
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", owner.getId());
    }

    @Test
    @DisplayName("Pitfall 3: Duas requisições simultâneas disputando a mesma chave PENDING terminam em exatamente 1 sucesso (200) e 1 erro (400) (5 rodadas)")
    void concurrentPortraitUpdates_oneSuccessOneBadRequest() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++) {
                String key = UUID.randomUUID() + ".png";
                mediaAssetRepository.save(MediaAsset.builder()
                        .storageKey(key)
                        .ownerId(owner.getId())
                        .contentType("image/png")
                        .sizeBytes(1000L)
                        .width(10)
                        .height(10)
                        .status(MediaAssetStatus.PENDING)
                        .createdAt(Instant.now())
                        .build());

                CountDownLatch startGun = new CountDownLatch(1);
                AtomicInteger successCount = new AtomicInteger(0);
                AtomicInteger badRequestCount = new AtomicInteger(0);
                List<Future<Void>> futures = new ArrayList<>();

                // Thread 1 para charA
                futures.add(executor.submit(() -> {
                    startGun.await(5, TimeUnit.SECONDS);
                    MvcResult res = mockMvc.perform(put("/api/characters/{id}/portrait", charA.getId())
                                    .header(HttpHeaders.AUTHORIZATION, token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(new PortraitRequest(key))))
                            .andReturn();
                    int status = res.getResponse().getStatus();
                    if (status == 200) successCount.incrementAndGet();
                    else if (status == 400) badRequestCount.incrementAndGet();
                    return null;
                }));

                // Thread 2 para charB
                futures.add(executor.submit(() -> {
                    startGun.await(5, TimeUnit.SECONDS);
                    MvcResult res = mockMvc.perform(put("/api/characters/{id}/portrait", charB.getId())
                                    .header(HttpHeaders.AUTHORIZATION, token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(new PortraitRequest(key))))
                            .andReturn();
                    int status = res.getResponse().getStatus();
                    if (status == 200) successCount.incrementAndGet();
                    else if (status == 400) badRequestCount.incrementAndGet();
                    return null;
                }));

                startGun.countDown();

                for (Future<Void> f : futures) {
                    f.get(10, TimeUnit.SECONDS);
                }

                assertThat(successCount.get()).as("Rodada " + round + " sucesso").isEqualTo(1);
                assertThat(badRequestCount.get()).as("Rodada " + round + " bad request").isEqualTo(1);
            }
        } finally {
            executor.shutdown();
        }
    }
}
