package com.chronicles.service;

import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Slf4j
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class MinioStorageCompatibilityTest {

    @Container
    static GenericContainer<?> minioContainer = new GenericContainer<>(DockerImageName.parse("quay.io/minio/minio:latest"))
            .withCommand("server /data")
            .withEnv("MINIO_ROOT_USER", "minioadmin")
            .withEnv("MINIO_ROOT_PASSWORD", "minioadmin")
            .withExposedPorts(9000)
            .waitingFor(Wait.forHttp("/minio/health/live"));

    @DynamicPropertySource
    static void minioProperties(DynamicPropertyRegistry registry) {
        String host = minioContainer.getHost();
        int port = minioContainer.getMappedPort(9000);
        String endpoint = "http://" + host + ":" + port;
        registry.add("minio.url", () -> endpoint);
        registry.add("minio.access-key", () -> "minioadmin");
        registry.add("minio.secret-key", () -> "minioadmin");
        registry.add("minio.bucket-name", () -> "compat-test");
        registry.add("minio.bootstrap-bucket", () -> "true");
        registry.add("media.public-base-url", () -> endpoint + "/compat-test");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private MinioFileStorageService minioFileStorageService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<UUID> createdUserIds = new ArrayList<>();
    private final List<UUID> createdAssetIds = new ArrayList<>();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private byte[] validPngBytes;

    @BeforeEach
    void setUp() throws Exception {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, 10, 10);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        validPngBytes = baos.toByteArray();
    }

    @AfterEach
    void tearDown() {
        for (UUID assetId : createdAssetIds) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE id = ?", assetId);
        }
        for (UUID userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM media_upload_attempts WHERE user_id = ?", userId);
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

    @Test
    @DisplayName("Upload against MinIO container produces anonymous public 200 GET with correct Content-Type")
    void uploadAndAnonymousGet_success() throws Exception {
        User user = newUser("minio_compat");
        MockMultipartFile file = new MockMultipartFile("file", "test.png", "image/png", validPngBytes);

        MvcResult result = mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, token(user)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").isString())
                .andExpect(jsonPath("$.url").isString())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        String key = com.jayway.jsonpath.JsonPath.read(body, "$.key");
        String publicUrl = com.jayway.jsonpath.JsonPath.read(body, "$.url");

        mediaAssetRepository.findByStorageKey(key).ifPresent(a -> createdAssetIds.add(a.getId()));

        // Anonymous GET request without any headers/cookies
        HttpRequest getReq = HttpRequest.newBuilder()
                .uri(URI.create(publicUrl))
                .GET()
                .build();

        HttpResponse<byte[]> getRes = httpClient.send(getReq, HttpResponse.BodyHandlers.ofByteArray());

        assertThat(getRes.statusCode()).isEqualTo(200);
        assertThat(getRes.headers().firstValue("Content-Type")).isPresent();
        assertThat(getRes.headers().firstValue("Content-Type").get()).contains("image/");
        assertThat(getRes.body().length).isPositive();

        // Log headers for SUMMARY records
        log.info("MinIO Anonymous GET Headers: Content-Type={}, Cache-Control={}, X-Content-Type-Options={}",
                getRes.headers().firstValue("Content-Type").orElse("absent"),
                getRes.headers().firstValue("Cache-Control").orElse("absent"),
                getRes.headers().firstValue("X-Content-Type-Options").orElse("absent"));
    }

    @Test
    @DisplayName("Anonymous GET of bucket root does not answer 200 (anonymous listing forbidden)")
    void anonymousBucketListing_forbidden() throws Exception {
        String host = minioContainer.getHost();
        int port = minioContainer.getMappedPort(9000);
        String bucketUrl = "http://" + host + ":" + port + "/compat-test";

        HttpRequest getReq = HttpRequest.newBuilder()
                .uri(URI.create(bucketUrl))
                .GET()
                .build();

        HttpResponse<String> getRes = httpClient.send(getReq, HttpResponse.BodyHandlers.ofString());
        assertThat(getRes.statusCode()).isNotEqualTo(200);
    }

    @Test
    @DisplayName("bootstrapBucket is idempotent: calling a second time does not throw")
    void bootstrapBucket_isIdempotent() {
        assertThatCode(() -> minioFileStorageService.bootstrapBucket())
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("FileStorageService.list() lists objects; remove(key) deletes object and anonymous GET no longer returns 200")
    void listAndRemove_behavior() throws Exception {
        User user = newUser("minio_list");
        MockMultipartFile file = new MockMultipartFile("file", "list-test.png", "image/png", validPngBytes);

        MvcResult result = mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, token(user)))
                .andExpect(status().isCreated())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        String key = com.jayway.jsonpath.JsonPath.read(body, "$.key");
        String publicUrl = com.jayway.jsonpath.JsonPath.read(body, "$.url");
        mediaAssetRepository.findByStorageKey(key).ifPresent(a -> createdAssetIds.add(a.getId()));

        // Verify list() contains the uploaded key
        List<StoredObject> objects = fileStorageService.list();
        assertThat(objects).anyMatch(o -> o.key().equals(key) && o.size() > 0);

        // Remove the object
        fileStorageService.remove(key);

        // Verify anonymous GET no longer returns 200 (returns 404)
        HttpRequest getReq = HttpRequest.newBuilder()
                .uri(URI.create(publicUrl))
                .GET()
                .build();
        HttpResponse<Void> getRes = httpClient.send(getReq, HttpResponse.BodyHandlers.discarding());
        assertThat(getRes.statusCode()).isNotEqualTo(200);

        // Verify list() no longer contains the removed object
        List<StoredObject> afterRemove = fileStorageService.list();
        assertThat(afterRemove).noneMatch(o -> o.key().equals(key));
    }
}
