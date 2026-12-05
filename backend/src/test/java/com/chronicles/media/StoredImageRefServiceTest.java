package com.chronicles.media;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.repository.UserRepository;
import com.chronicles.exception.CodedResponseStatusException;
import com.chronicles.service.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@SpringBootTest
class StoredImageRefServiceTest {

    @Autowired
    private StoredImageRefService storedImageRefService;

    @Autowired
    private MediaAssetRepository mediaAssetRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private FileStorageService fileStorageService;

    private TransactionTemplate txTemplate;

    private User userA;
    private User userB;
    private UUID campaignA;
    private UUID campaignB;

    @BeforeEach
    void setUp() {
        txTemplate = new TransactionTemplate(transactionManager);

        String u = UUID.randomUUID().toString().substring(0, 8);
        userA = userRepository.save(User.builder()
                .username("usera_" + u)
                .email("usera_" + u + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());

        userB = userRepository.save(User.builder()
                .username("userb_" + u)
                .email("userb_" + u + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());

        Campaign camp1 = campaignRepository.save(Campaign.builder()
                .name("Camp A")
                .dm(userA)
                .inviteCode("CA" + u.substring(0, 6))
                .build());
        campaignA = camp1.getId();

        Campaign camp2 = campaignRepository.save(Campaign.builder()
                .name("Camp B")
                .dm(userB)
                .inviteCode("CB" + u.substring(0, 6))
                .build());
        campaignB = camp2.getId();
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM media_assets WHERE owner_id IN (?, ?)", userA.getId(), userB.getId());
        jdbcTemplate.update("DELETE FROM campaign_players WHERE campaign_id IN (?, ?)", campaignA, campaignB);
        jdbcTemplate.update("DELETE FROM campaigns WHERE id IN (?, ?)", campaignA, campaignB);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?)", userA.getId(), userB.getId());
    }

    private MediaAsset createAsset(String key, UUID ownerId, UUID campaignId, MediaAssetStatus status) {
        return mediaAssetRepository.save(MediaAsset.builder()
                .storageKey(key)
                .ownerId(ownerId)
                .campaignId(campaignId)
                .contentType("image/png")
                .sizeBytes(1000L)
                .width(10)
                .height(10)
                .status(status)
                .createdAt(Instant.now())
                .confirmedAt(status == MediaAssetStatus.CONFIRMED ? Instant.now() : null)
                .build());
    }

    private String validKey() {
        return UUID.randomUUID() + ".png";
    }

    @Test
    @DisplayName("Propagation.MANDATORY: chamar resolve ou release fora de transação lança IllegalTransactionStateException")
    void shouldRequireTransaction() {
        String key = validKey();
        assertThatThrownBy(() -> storedImageRefService.resolve(key, null, ImageScope.personal(userA.getId())))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThatThrownBy(() -> storedImageRefService.release(key))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    @DisplayName("resolve(null, null, scope) devolve null; resolve('  ', K, scope) devolve null e apaga K")
    void shouldHandleNullAndBlankClearing() {
        String k = validKey();
        createAsset(k, userA.getId(), null, MediaAssetStatus.CONFIRMED);

        String result1 = txTemplate.execute(status ->
                storedImageRefService.resolve(null, null, ImageScope.personal(userA.getId()))
        );
        assertThat(result1).isNull();

        String result2 = txTemplate.execute(status ->
                storedImageRefService.resolve("   ", k, ImageScope.personal(userA.getId()))
        );
        assertThat(result2).isNull();
        assertThat(mediaAssetRepository.findByStorageKey(k)).isEmpty();
        verify(fileStorageService, times(1)).remove(k);
    }

    @Test
    @DisplayName("resolve(K, K, scope) preserva status CONFIRMED; se K não existe no banco devolve null")
    void shouldHandleSameKeyResend() {
        String k = validKey();
        createAsset(k, userA.getId(), null, MediaAssetStatus.CONFIRMED);

        String result = txTemplate.execute(status ->
                storedImageRefService.resolve(k, k, ImageScope.personal(userA.getId()))
        );
        assertThat(result).isEqualTo(k);
        MediaAsset asset = mediaAssetRepository.findByStorageKey(k).orElseThrow();
        assertThat(asset.getStatus()).isEqualTo(MediaAssetStatus.CONFIRMED);

        String missingKey = validKey();
        String missingResult = txTemplate.execute(status ->
                storedImageRefService.resolve(missingKey, missingKey, ImageScope.personal(userA.getId()))
        );
        assertThat(missingResult).isNull();
    }

    @Test
    @DisplayName("Escopos: dono errado, escopo pessoal x campanha ou campanha cruzada lançam 400")
    void shouldEnforceScopeRules() {
        // Chave pessoal de userB
        String keyB = validKey();
        createAsset(keyB, userB.getId(), null, MediaAssetStatus.PENDING);

        assertThatThrownBy(() -> txTemplate.execute(s ->
                storedImageRefService.resolve(keyB, null, ImageScope.personal(userA.getId()))
        )).isInstanceOf(ResponseStatusException.class)
          .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));

        // Chave de campanha A contra escopo pessoal
        String keyCampA = validKey();
        createAsset(keyCampA, userA.getId(), campaignA, MediaAssetStatus.PENDING);

        assertThatThrownBy(() -> txTemplate.execute(s ->
                storedImageRefService.resolve(keyCampA, null, ImageScope.personal(userA.getId()))
        )).isInstanceOf(ResponseStatusException.class);

        // Chave pessoal contra escopo de campanha
        String keyPersonalA = validKey();
        createAsset(keyPersonalA, userA.getId(), null, MediaAssetStatus.PENDING);

        assertThatThrownBy(() -> txTemplate.execute(s ->
                storedImageRefService.resolve(keyPersonalA, null, ImageScope.campaign(campaignA))
        )).isInstanceOf(ResponseStatusException.class);

        // Chave da campanha A contra campanha B
        assertThatThrownBy(() -> txTemplate.execute(s ->
                storedImageRefService.resolve(keyCampA, null, ImageScope.campaign(campaignB))
        )).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    @DisplayName("D-12: chave CONFIRMED (em uso em outra entidade) é recusada com 400 e K1 não é apagada")
    void shouldRejectAlreadyConfirmedKeyAndPreserveCurrent() {
        String k1 = validKey();
        createAsset(k1, userA.getId(), null, MediaAssetStatus.CONFIRMED);

        String k2 = validKey();
        createAsset(k2, userA.getId(), null, MediaAssetStatus.CONFIRMED); // já confirmada

        assertThatThrownBy(() -> txTemplate.execute(status ->
                storedImageRefService.resolve(k2, k1, ImageScope.personal(userA.getId()))
        )).isInstanceOf(CodedResponseStatusException.class)
          .satisfies(e -> {
              CodedResponseStatusException ce = (CodedResponseStatusException) e;
              assertThat(ce.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
              assertThat(ce.getCode()).isEqualTo(CodedResponseStatusException.IMAGE_REJECTED);
          });

        // K1 continua existindo!
        assertThat(mediaAssetRepository.findByStorageKey(k1)).isPresent();
        verify(fileStorageService, never()).remove(k1);
    }

    @Test
    @DisplayName("Data URL, URL externa e chave fora do formato STORAGE_KEY_PATTERN lançam 400 com IMAGE_REJECTED")
    void shouldRejectMalformedOrExternalKeys() {
        assertThatThrownBy(() -> txTemplate.execute(s ->
                storedImageRefService.resolve("data:image/png;base64,AAA", null, ImageScope.personal(userA.getId()))
        )).isInstanceOf(CodedResponseStatusException.class)
          .satisfies(e -> assertThat(((CodedResponseStatusException) e).getCode()).isEqualTo(CodedResponseStatusException.IMAGE_REJECTED));

        assertThatThrownBy(() -> txTemplate.execute(s ->
                storedImageRefService.resolve("https://cdn.example.com/x.png", null, ImageScope.personal(userA.getId()))
        )).isInstanceOf(CodedResponseStatusException.class)
          .satisfies(e -> assertThat(((CodedResponseStatusException) e).getCode()).isEqualTo(CodedResponseStatusException.IMAGE_REJECTED));

        assertThatThrownBy(() -> txTemplate.execute(s ->
                storedImageRefService.resolve(UUID.randomUUID().toString().toUpperCase() + ".PNG", null, ImageScope.personal(userA.getId()))
        )).isInstanceOf(CodedResponseStatusException.class)
          .satisfies(e -> assertThat(((CodedResponseStatusException) e).getCode()).isEqualTo(CodedResponseStatusException.IMAGE_REJECTED));
    }

    @Test
    @DisplayName("release(K) apaga K e remove do storage; release(null) e chave inexistente não fazem nada")
    void shouldReleaseAsset() {
        String k = validKey();
        createAsset(k, userA.getId(), null, MediaAssetStatus.CONFIRMED);

        txTemplate.executeWithoutResult(s -> storedImageRefService.release(k));

        assertThat(mediaAssetRepository.findByStorageKey(k)).isEmpty();
        verify(fileStorageService, times(1)).remove(k);

        txTemplate.executeWithoutResult(s -> storedImageRefService.release(null));
        txTemplate.executeWithoutResult(s -> storedImageRefService.release("   "));
        txTemplate.executeWithoutResult(s -> storedImageRefService.release(validKey()));
    }
}
