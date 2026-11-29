package com.chronicles.media;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.MediaAssetRepository;
import com.chronicles.service.AdminAuditLogger;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.chronicles.media.MediaAssetService.STORAGE_KEY_PATTERN;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminImageRemovalService {

    private final ImageReferenceRegistry imageReferenceRegistry;
    private final MediaAssetRepository mediaAssetRepository;
    private final MediaAssetService mediaAssetService;
    private final AdminAuditLogger adminAuditLogger;
    private final CampaignRepository campaignRepository;

    /**
     * Remove qualquer imagem do sistema por chave de armazenamento (D-08, FR-IMG-14).
     * <p>
     * Ordem de locks unificada (NW-01):
     * 1. Trava a linha da campanha (se a imagem pertencer a uma campanha) via findByIdForUpdate.
     * 2. Trava linhas de entidades afetadas via SELECT ... FOR UPDATE (ImageReferenceRegistry.lockReferences).
     * 3. Trava a linha em media_assets via findByStorageKeyForUpdate.
     * <p>
     * Se o ator não for ROLE_ADMIN, ou a chave for nula/inválida, ou a imagem não existir em nenhuma entidade nem em media_assets,
     * retorna HTTP 404 uniforme para evitar oráculos de enumeração (T-12-28).
     */
    @Transactional
    public void removeByKey(String key, User actor) {
        if (actor == null || actor.getRole() != Role.ROLE_ADMIN || key == null || !STORAGE_KEY_PATTERN.matcher(key).matches()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Imagem não encontrada");
        }

        // 1. Se a imagem pertence a uma campanha, trava a linha da campanha primeiro para evitar deadlock contra deleteCampaign
        mediaAssetRepository.findByStorageKey(key)
                .map(MediaAsset::getCampaignId)
                .ifPresent(campaignRepository::findByIdForUpdate);

        // 2. Trava as linhas das entidades afetadas
        List<ImageReference> references = imageReferenceRegistry.lockReferences(key);

        // 3. Trava o asset em seguida
        Optional<MediaAsset> assetOpt = mediaAssetRepository.findByStorageKeyForUpdate(key);

        if (references.isEmpty() && assetOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Imagem não encontrada");
        }

        if (!references.isEmpty()) {
            for (ImageReference ref : references) {
                imageReferenceRegistry.clear(ref, key);
                UUID ownerId = assetOpt.map(MediaAsset::getOwnerId).orElse(ref.ownerId());
                adminAuditLogger.logImageRemoval(
                        "IMAGE_REMOVE_ADMIN",
                        actor,
                        ref.entity(),
                        ref.entityId(),
                        ref.campaignId(),
                        ownerId,
                        key
                );
            }
        } else {
            UUID ownerId = assetOpt.get().getOwnerId();
            adminAuditLogger.logImageRemoval(
                    "IMAGE_REMOVE_ADMIN",
                    actor,
                    "none",
                    null,
                    null,
                    ownerId,
                    key
            );
        }

        assetOpt.ifPresent(mediaAssetService::deleteAssetAndObject);
    }
}
