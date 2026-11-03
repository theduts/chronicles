package com.chronicles.controller;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import io.minio.MinioClient;
import io.minio.RemoveObjectArgs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.CRC32;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "minio.bootstrap-bucket=true")
class UploadControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private MinioClient minioClient;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Value("${minio.bucket-name}")
    private String bucketName;

    @Value("${media.public-base-url:http://localhost:9000/chronicles}")
    private String publicBaseUrl;

    private User testUser;
    private String authToken;
    private String uploadedKey;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        testUser = userRepository.save(User.builder()
                .username("uploader_" + unique)
                .email("uploader_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
        authToken = "Bearer " + jwtService.generateToken(testUser);
    }

    @AfterEach
    void tearDown() {
        if (uploadedKey != null) {
            try {
                minioClient.removeObject(
                        RemoveObjectArgs.builder()
                                .bucket(bucketName)
                                .object(uploadedKey)
                                .build()
                );
            } catch (Exception ignored) {}
        }
        if (testUser != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id = ?", testUser.getId());
            userRepository.deleteById(testUser.getId());
        }
    }

    @Test
    @DisplayName("Upload tracer: PNG with tEXt metadata and evil name is sanitized, stored in MinIO and accessible via anonymous GET")
    void uploadImage_validPngWithMetadata_sanitizedAndAccessibleAnonymously() throws Exception {
        byte[] pngBytes = createPngWithTextChunk();
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "../evil.svg",
                "text/html",
                pngBytes
        );

        MvcResult result = mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, authToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value(org.hamcrest.Matchers.matchesPattern("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.png$")))
                .andReturn();

        String responseJson = result.getResponse().getContentAsString();
        String key = com.jayway.jsonpath.JsonPath.read(responseJson, "$.key");
        String url = com.jayway.jsonpath.JsonPath.read(responseJson, "$.url");
        this.uploadedKey = key;

        String expectedUrl = (publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl) + "/" + key;
        assertThat(url).isEqualTo(expectedUrl);

        Optional<MediaAsset> assetOpt = mediaAssetRepository.findByStorageKey(key);
        assertThat(assetOpt).isPresent();
        MediaAsset asset = assetOpt.get();
        assertThat(asset.getOwnerId()).isEqualTo(testUser.getId());
        assertThat(asset.getCampaignId()).isNull();
        assertThat(asset.getStatus()).isEqualTo(MediaAssetStatus.PENDING);
        assertThat(asset.getContentType()).isEqualTo("image/png");
        assertThat(asset.getSizeBytes()).isGreaterThan(0);

        // Anonymous GET via HttpClient
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest getRequest = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();
        HttpResponse<byte[]> getResponse = client.send(getRequest, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(getResponse.statusCode()).isEqualTo(200);
        assertThat(getResponse.headers().firstValue("Content-Type")).contains("image/png");

        byte[] downloadedBytes = getResponse.body();
        assertThat(downloadedBytes.length).isEqualTo(asset.getSizeBytes());

        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(downloadedBytes));
        assertThat(decoded).isNotNull();

        String bodyStr = new String(downloadedBytes, StandardCharsets.ISO_8859_1);
        assertThat(bodyStr).doesNotContain("tEXt");
    }

    @Test
    @DisplayName("Upload SVG text disguised as png returns 400 and creates no media_asset row")
    void uploadImage_svgText_returns400AndNoRow() throws Exception {
        byte[] svgBytes = "<svg xmlns=\"http://www.w3.org/2000/svg\"><circle r=\"10\"/></svg>".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "avatar.png",
                "image/png",
                svgBytes
        );

        mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, authToken))
                .andExpect(status().isBadRequest());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM media_assets WHERE owner_id = ?",
                Integer.class,
                testUser.getId()
        );
        assertThat(count).isZero();
    }

    @Test
    @DisplayName("Upload empty file returns 400 Bad Request")
    void uploadImage_emptyFile_returns400() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "empty.png",
                "image/png",
                new byte[0]
        );

        mockMvc.perform(multipart("/api/uploads/images")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, authToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Upload without authorization returns 401/403")
    void uploadImage_unauthenticated_returnsForbidden() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "avatar.png",
                "image/png",
                new byte[]{1, 2, 3}
        );

        mockMvc.perform(multipart("/api/uploads/images")
                        .file(file))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/uploads/images/{key} is not public and no longer returns image bytes")
    void getImage_notPublic_noLongerReturnsImageBytes() throws Exception {
        String testKey = UUID.randomUUID() + ".png";

        // Unauthenticated request is rejected (401 or 403)
        mockMvc.perform(get("/api/uploads/images/" + testKey))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(401, 403));

        // Authenticated request returns 405 Method Not Allowed (only DELETE is mapped), never 200 with bytes
        mockMvc.perform(get("/api/uploads/images/" + testKey)
                        .header(HttpHeaders.AUTHORIZATION, authToken))
                .andExpect(status().isMethodNotAllowed());
    }

    private byte[] createPngWithTextChunk() throws Exception {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 10, 10);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        byte[] basePng = baos.toByteArray();

        byte[] keyword = "Comment".getBytes(StandardCharsets.ISO_8859_1);
        byte[] text = "Secret GPS metadata".getBytes(StandardCharsets.ISO_8859_1);
        byte[] chunkData = new byte[keyword.length + 1 + text.length];
        System.arraycopy(keyword, 0, chunkData, 0, keyword.length);
        chunkData[keyword.length] = 0;
        System.arraycopy(text, 0, chunkData, keyword.length + 1, text.length);

        CRC32 crc = new CRC32();
        crc.update("tEXt".getBytes(StandardCharsets.US_ASCII));
        crc.update(chunkData);
        long crcVal = crc.getValue();

        ByteArrayOutputStream withText = new ByteArrayOutputStream();
        withText.write(basePng, 0, 33); // PNG signature (8) + IHDR (25) = 33

        int len = chunkData.length;
        withText.write((len >> 24) & 0xFF);
        withText.write((len >> 16) & 0xFF);
        withText.write((len >> 8) & 0xFF);
        withText.write(len & 0xFF);
        withText.write("tEXt".getBytes(StandardCharsets.US_ASCII));
        withText.write(chunkData);
        withText.write((int) ((crcVal >> 24) & 0xFF));
        withText.write((int) ((crcVal >> 16) & 0xFF));
        withText.write((int) ((crcVal >> 8) & 0xFF));
        withText.write((int) (crcVal & 0xFF));

        withText.write(basePng, 33, basePng.length - 33);
        return withText.toByteArray();
    }
}
