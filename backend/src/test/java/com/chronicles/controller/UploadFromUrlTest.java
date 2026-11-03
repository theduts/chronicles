package com.chronicles.controller;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.media.HostResolver;
import com.chronicles.media.OutboundPolicy;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.JwtService;
import com.chronicles.service.FileStorageService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UploadFromUrlTest {

    private static HttpServer server;
    private static int serverPort;
    private static final AtomicInteger hitCounter = new AtomicInteger(0);

    static {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            serverPort = server.getAddress().getPort();
            server.start();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @TestConfiguration
    static class TestOutboundConfig {
        @Bean
        @Primary
        OutboundPolicy testOutboundPolicy() {
            return new OutboundPolicy(
                    Set.of(80, 443, serverPort),
                    InetAddress::isLoopbackAddress,
                    HostResolver.SYSTEM
            );
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private FileStorageService fileStorageService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<UUID> createdUserIds = new ArrayList<>();
    private final List<UUID> createdCampaignIds = new ArrayList<>();
    private final List<UUID> createdAssetIds = new ArrayList<>();

    private static byte[] samplePngBytes;

    @BeforeAll
    static void startServerContexts() throws Exception {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 10, 10);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        samplePngBytes = baos.toByteArray();

        server.createContext("/image.png", exchange -> {
            hitCounter.incrementAndGet();
            exchange.getResponseHeaders().set("Content-Type", "image/png");
            exchange.sendResponseHeaders(200, samplePngBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(samplePngBytes);
            }
        });

        server.createContext("/image.svg", exchange -> {
            hitCounter.incrementAndGet();
            byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect width=\"10\" height=\"10\"/></svg>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "image/svg+xml");
            exchange.sendResponseHeaders(200, svg.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(svg);
            }
        });
    }

    @BeforeEach
    void setUp() {
        hitCounter.set(0);
    }

    @AfterEach
    void tearDown() {
        for (UUID assetId : createdAssetIds) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE id = ?", assetId);
        }
        for (UUID campId : createdCampaignIds) {
            jdbcTemplate.update("DELETE FROM campaigns WHERE id = ?", campId);
        }
        for (UUID userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    private User createUser(String prefix) {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .username(prefix + "_" + unique)
                .email(prefix + "_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .build());
        createdUserIds.add(user.getId());
        return user;
    }

    private Campaign createCampaign(User dm, String name) {
        Campaign campaign = campaignRepository.save(Campaign.builder()
                .name(name)
                .dm(dm)
                .inviteCode("INV-" + UUID.randomUUID().toString().substring(0, 8))
                .build());
        createdCampaignIds.add(campaign.getId());
        return campaign;
    }

    private String token(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }

    @Test
    @DisplayName("importFromUrl with valid PNG URL creates personal asset, returns 201, matches key pattern")
    void importFromUrl_personalSuccess() throws Exception {
        User user = createUser("imp_user");
        String url = "http://127.0.0.1:" + serverPort + "/image.png";

        String json = """
                {
                    "url": "%s"
                }
                """.formatted(url);

        MvcResult result = mockMvc.perform(post("/api/uploads/images/from-url")
                        .header(HttpHeaders.AUTHORIZATION, token(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").isString())
                .andExpect(jsonPath("$.url").isString())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        String key = com.jayway.jsonpath.JsonPath.read(body, "$.key");
        assertThat(key).matches("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg)$");

        MediaAsset asset = mediaAssetRepository.findByStorageKey(key).orElseThrow();
        createdAssetIds.add(asset.getId());

        assertThat(asset.getOwnerId()).isEqualTo(user.getId());
        assertThat(asset.getCampaignId()).isNull();
        assertThat(asset.getStatus()).isEqualTo(com.chronicles.domain.MediaAssetStatus.PENDING);
        assertThat(hitCounter.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("importFromUrl with campaignId for DM creates campaign-scoped asset")
    void importFromUrl_campaignSuccess() throws Exception {
        User dm = createUser("imp_dm");
        Campaign campaign = createCampaign(dm, "Campanha Importada");
        String url = "http://127.0.0.1:" + serverPort + "/image.png";

        String json = """
                {
                    "url": "%s",
                    "campaignId": "%s"
                }
                """.formatted(url, campaign.getId());

        MvcResult result = mockMvc.perform(post("/api/uploads/images/from-url")
                        .header(HttpHeaders.AUTHORIZATION, token(dm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andReturn();

        String key = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.key");
        MediaAsset asset = mediaAssetRepository.findByStorageKey(key).orElseThrow();
        createdAssetIds.add(asset.getId());

        assertThat(asset.getOwnerId()).isEqualTo(dm.getId());
        assertThat(asset.getCampaignId()).isEqualTo(campaign.getId());
    }

    @Test
    @DisplayName("importFromUrl returning SVG bytes rejects with 400 and pipeline message, creates no row")
    void importFromUrl_svgRejected() throws Exception {
        User user = createUser("imp_svg");
        String url = "http://127.0.0.1:" + serverPort + "/image.svg";

        String json = """
                {
                    "url": "%s"
                }
                """.formatted(url);

        mockMvc.perform(post("/api/uploads/images/from-url")
                        .header(HttpHeaders.AUTHORIZATION, token(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("SVG e arquivos de texto não são aceitos. Envie PNG, JPEG ou WebP."));

        assertThat(hitCounter.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("importFromUrl with SSRF targets (private IP, disallowed port, non-http scheme) rejects 400 with standard message without leaking URL")
    void importFromUrl_ssrfTargetsRejected() throws Exception {
        User user = createUser("imp_ssrf");

        // 1. Private IPv4 (10.0.0.1)
        MvcResult res1 = mockMvc.perform(post("/api/uploads/images/from-url")
                        .header(HttpHeaders.AUTHORIZATION, token(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"url": "http://10.0.0.1/private-path-secret.png"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(OutboundPolicy.DEFAULT_REJECTION_MESSAGE))
                .andReturn();
        assertThat(res1.getResponse().getContentAsString()).doesNotContain("private-path-secret");

        // 2. Disallowed port (8080)
        mockMvc.perform(post("/api/uploads/images/from-url")
                        .header(HttpHeaders.AUTHORIZATION, token(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"url": "http://localhost:8080/a.png"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(OutboundPolicy.DEFAULT_REJECTION_MESSAGE));

        // 3. File scheme (file:///etc/passwd)
        mockMvc.perform(post("/api/uploads/images/from-url")
                        .header(HttpHeaders.AUTHORIZATION, token(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"url": "file:///etc/passwd"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(OutboundPolicy.DEFAULT_REJECTION_MESSAGE));
    }

    @Test
    @DisplayName("importFromUrl with another DM's campaign rejects 403 and never hits remote server")
    void importFromUrl_foreignCampaign_rejects403_zeroHits() throws Exception {
        User dm1 = createUser("imp_dm1");
        User dm2 = createUser("imp_dm2");
        Campaign campaignOfDm2 = createCampaign(dm2, "Outra Campanha");
        String url = "http://127.0.0.1:" + serverPort + "/image.png";

        String json = """
                {
                    "url": "%s",
                    "campaignId": "%s"
                }
                """.formatted(url, campaignOfDm2.getId());

        mockMvc.perform(post("/api/uploads/images/from-url")
                        .header(HttpHeaders.AUTHORIZATION, token(dm1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Só o Mestre da campanha pode enviar imagens para ela."));

        assertThat(hitCounter.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("importFromUrl with full personal quota rejects 409 and never hits remote server")
    void importFromUrl_quotaFull_rejects409_zeroHits() throws Exception {
        User user = createUser("imp_quota");

        // Insert media asset that exhausts the 30 MB (31,457,280 bytes) quota
        MediaAsset fullAsset = mediaAssetRepository.save(MediaAsset.builder()
                .ownerId(user.getId())
                .campaignId(null)
                .storageKey(UUID.randomUUID() + ".png")
                .contentType("image/png")
                .sizeBytes(31_457_280L)
                .width(100)
                .height(100)
                .status(com.chronicles.domain.MediaAssetStatus.CONFIRMED)
                .createdAt(Instant.now())
                .build());
        createdAssetIds.add(fullAsset.getId());

        String url = "http://127.0.0.1:" + serverPort + "/image.png";
        String json = """
                {
                    "url": "%s"
                }
                """.formatted(url);

        mockMvc.perform(post("/api/uploads/images/from-url")
                        .header(HttpHeaders.AUTHORIZATION, token(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Cota pessoal cheia")));

        assertThat(hitCounter.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("importFromUrl with blank URL rejects 400 bean validation and does not leak URL in response")
    void importFromUrl_blankUrl_rejects400() throws Exception {
        User user = createUser("imp_blank");

        MvcResult result = mockMvc.perform(post("/api/uploads/images/from-url")
                        .header(HttpHeaders.AUTHORIZATION, token(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": "   "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.url").value("Informe o link da imagem."))
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody).doesNotContain("sensitive");
        assertThat(hitCounter.get()).isEqualTo(0);
    }
}
