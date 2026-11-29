package com.chronicles.media;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.service.AdminAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminImageRemovalServiceTest {

    @Mock
    private ImageReferenceRegistry imageReferenceRegistry;

    @Mock
    private MediaAssetRepository mediaAssetRepository;

    @Mock
    private MediaAssetService mediaAssetService;

    @Mock
    private AdminAuditLogger adminAuditLogger;

    @Mock
    private CampaignRepository campaignRepository;

    @InjectMocks
    private AdminImageRemovalService adminImageRemovalService;

    private User adminUser;
    private User regularUser;
    private final String validKey = "11111111-1111-1111-1111-111111111111.png";

    @BeforeEach
    void setUp() {
        adminUser = User.builder()
                .id(UUID.randomUUID())
                .username("admin")
                .role(Role.ROLE_ADMIN)
                .build();

        regularUser = User.builder()
                .id(UUID.randomUUID())
                .username("user")
                .role(Role.ROLE_USER)
                .build();
    }

    @Test
    @DisplayName("ROLE_ADMIN: trava campanha antes de entidades e asset quando a imagem tem campaignId (NW-01)")
    void removeByKey_withCampaign_locksCampaignFirst() {
        UUID campaignId = UUID.randomUUID();
        MediaAsset asset = MediaAsset.builder()
                .id(UUID.randomUUID())
                .storageKey(validKey)
                .campaignId(campaignId)
                .ownerId(UUID.randomUUID())
                .build();

        when(mediaAssetRepository.findByStorageKey(validKey)).thenReturn(Optional.of(asset));
        when(imageReferenceRegistry.lockReferences(validKey)).thenReturn(Collections.emptyList());
        when(mediaAssetRepository.findByStorageKeyForUpdate(validKey)).thenReturn(Optional.of(asset));

        adminImageRemovalService.removeByKey(validKey, adminUser);

        InOrder inOrder = inOrder(campaignRepository, imageReferenceRegistry, mediaAssetRepository, mediaAssetService);
        inOrder.verify(campaignRepository).findByIdForUpdate(campaignId);
        inOrder.verify(imageReferenceRegistry).lockReferences(validKey);
        inOrder.verify(mediaAssetRepository).findByStorageKeyForUpdate(validKey);
        inOrder.verify(mediaAssetService).deleteAssetAndObject(asset);
    }

    @Test
    @DisplayName("ROLE_ADMIN: imagem pessoal sem campaignId não trava campaignRepository")
    void removeByKey_withoutCampaign_doesNotLockCampaign() {
        MediaAsset asset = MediaAsset.builder()
                .id(UUID.randomUUID())
                .storageKey(validKey)
                .campaignId(null)
                .ownerId(UUID.randomUUID())
                .build();

        when(mediaAssetRepository.findByStorageKey(validKey)).thenReturn(Optional.of(asset));
        when(imageReferenceRegistry.lockReferences(validKey)).thenReturn(Collections.emptyList());
        when(mediaAssetRepository.findByStorageKeyForUpdate(validKey)).thenReturn(Optional.of(asset));

        adminImageRemovalService.removeByKey(validKey, adminUser);

        verify(campaignRepository, never()).findByIdForUpdate(any());
        verify(imageReferenceRegistry).lockReferences(validKey);
        verify(mediaAssetService).deleteAssetAndObject(asset);
    }

    @Test
    @DisplayName("ROLE_USER: usuário comum é rejeitado com 404 uniforme (mitigação de enumeração)")
    void removeByKey_regularUser_throwsNotFound() {
        assertThatThrownBy(() -> adminImageRemovalService.removeByKey(validKey, regularUser))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404 NOT_FOUND");

        verifyNoInteractions(campaignRepository, imageReferenceRegistry, mediaAssetRepository, mediaAssetService);
    }

    @Test
    @DisplayName("ROLE_ADMIN: imagem inexistente em referências e media_assets retorna 404 uniforme")
    void removeByKey_notFound_throwsNotFound() {
        when(mediaAssetRepository.findByStorageKey(validKey)).thenReturn(Optional.empty());
        when(imageReferenceRegistry.lockReferences(validKey)).thenReturn(Collections.emptyList());
        when(mediaAssetRepository.findByStorageKeyForUpdate(validKey)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminImageRemovalService.removeByKey(validKey, adminUser))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404 NOT_FOUND");
    }
}
