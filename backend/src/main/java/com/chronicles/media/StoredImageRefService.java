package com.chronicles.media;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.MediaAssetStatus;
import com.chronicles.exception.CodedResponseStatusException;
import com.chronicles.repository.MediaAssetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.util.Objects;

/**
 * Ponto único para resolução e validação de chaves de imagem persistidas.
 *
 * <p>Ordem de travamento unificada em toda a Fase 12:
 * <ol>
 *   <li>Linha da campanha (quando aplicável)</li>
 *   <li>Linha da entidade (personagem, NPC, lore, crônica, etc.)</li>
 *   <li>Linha de media_assets (via findByStorageKeyForUpdate)</li>
 * </ol>
 * Os chamadores deste serviço devem garantir que a linha da entidade já se encontra devidamente travada.
 */
@Service
@RequiredArgsConstructor
public class StoredImageRefService {

    private final MediaAssetRepository mediaAssetRepository;
    private final MediaAssetService mediaAssetService;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public String resolve(String requested, String current, ImageScope scope) {
        String req = (requested == null || requested.isBlank()) ? null : requested.trim();

        if (req != null && !MediaAssetService.STORAGE_KEY_PATTERN.matcher(req).matches()) {
            throw new CodedResponseStatusException(HttpStatus.BAD_REQUEST, "Imagem inválida ou já em uso. Envie a imagem novamente.", CodedResponseStatusException.IMAGE_REJECTED);
        }

        if (Objects.equals(req, current)) {
            if (current == null) {
                return null;
            }
            MediaAsset existingCurrent = mediaAssetRepository.findByStorageKeyForUpdate(current).orElse(null);
            if (existingCurrent == null) {
                return null;
            }
            if (existingCurrent.getStatus() == MediaAssetStatus.PENDING) {
                existingCurrent.setStatus(MediaAssetStatus.CONFIRMED);
                existingCurrent.setConfirmedAt(clock.instant());
            }
            return current;
        }

        if (req != null) {
            MediaAsset requestedAsset = mediaAssetRepository.findByStorageKeyForUpdate(req)
                    .filter(scope::accepts)
                    .filter(asset -> asset.getStatus() == MediaAssetStatus.PENDING)
                    .orElseThrow(() -> new CodedResponseStatusException(HttpStatus.BAD_REQUEST, "Imagem inválida ou já em uso. Envie a imagem novamente.", CodedResponseStatusException.IMAGE_REJECTED));

            requestedAsset.setStatus(MediaAssetStatus.CONFIRMED);
            requestedAsset.setConfirmedAt(clock.instant());
        }

        if (current != null && !current.equals(req)) {
            mediaAssetRepository.findByStorageKeyForUpdate(current)
                    .ifPresent(mediaAssetService::deleteAssetAndObject);
        }

        return req;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void release(String current) {
        if (current == null || current.isBlank()) {
            return;
        }
        mediaAssetRepository.findByStorageKeyForUpdate(current.trim())
                .ifPresent(mediaAssetService::deleteAssetAndObject);
    }
}

