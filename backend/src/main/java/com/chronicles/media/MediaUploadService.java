package com.chronicles.media;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.User;
import com.chronicles.dto.upload.UploadImageResponse;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.InputStream;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaUploadService {

    private final ImageProcessingService imageProcessingService;
    private final MediaAssetService mediaAssetService;
    private final FileStorageService fileStorageService;
    private final MediaUrlBuilder mediaUrlBuilder;
    private final CampaignRepository campaignRepository;
    private final RemoteImageFetcher remoteImageFetcher;
    private final MediaUploadRateLimitService mediaUploadRateLimitService;

    public UploadImageResponse upload(User user, UUID campaignId, MultipartFile file) {
        mediaUploadRateLimitService.checkAndRecord(user.getId());

        UUID resolvedCampaignId = resolveCampaignScope(user, campaignId);
        mediaAssetService.assertQuotaHasRoom(user.getId(), resolvedCampaignId);

        if (file == null || file.isEmpty()) {
            throw new ImageRejectedException("Selecione uma imagem para enviar.");
        }

        byte[] inputBytes;
        try (InputStream inputStream = file.getInputStream()) {
            inputBytes = BoundedReader.readAtMost(inputStream, ImageProcessingService.MAX_INPUT_BYTES);
        } catch (ImageRejectedException e) {
            throw e;
        } catch (Exception e) {
            log.error("Erro ao ler arquivo enviado", e);
            throw new ImageRejectedException("Não foi possível ler a imagem.");
        }

        return store(user, resolvedCampaignId, inputBytes);
    }

    public UploadImageResponse importFromUrl(User user, String url, UUID campaignId) {
        mediaUploadRateLimitService.checkAndRecord(user.getId());

        UUID resolvedCampaignId = resolveCampaignScope(user, campaignId);
        mediaAssetService.assertQuotaHasRoom(user.getId(), resolvedCampaignId);

        byte[] inputBytes = remoteImageFetcher.fetch(url);
        return store(user, resolvedCampaignId, inputBytes);
    }

    private UploadImageResponse store(User user, UUID campaignId, byte[] bytes) {
        ProcessedImage processed = imageProcessingService.process(bytes);
        MediaAsset asset = mediaAssetService.reserve(user.getId(), campaignId, processed);

        try {
            fileStorageService.put(asset.getStorageKey(), processed.bytes(), processed.contentType());
        } catch (RuntimeException e) {
            log.error("Falha ao salvar no storage, executando compensação para asset {}", asset.getId(), e);
            try {
                mediaAssetService.deleteRowOnly(asset.getId());
            } catch (Exception ex) {
                log.error("Falha ao compensar exclusão de linha em media_assets", ex);
            }
            throw e;
        }

        return new UploadImageResponse(asset.getStorageKey(), mediaUrlBuilder.publicUrl(asset.getStorageKey()));
    }

    UUID resolveCampaignScope(User user, UUID campaignId) {
        if (campaignId == null) {
            return null;
        }
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));
        if (!campaign.getDm().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Só o Mestre da campanha pode enviar imagens para ela.");
        }
        return campaign.getId();
    }
}
