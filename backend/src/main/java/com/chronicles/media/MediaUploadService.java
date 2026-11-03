package com.chronicles.media;

import com.chronicles.domain.MediaAsset;
import com.chronicles.domain.User;
import com.chronicles.dto.upload.UploadImageResponse;
import com.chronicles.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaUploadService {

    private final ImageProcessingService imageProcessingService;
    private final MediaAssetService mediaAssetService;
    private final FileStorageService fileStorageService;
    private final MediaUrlBuilder mediaUrlBuilder;

    public UploadImageResponse upload(User user, MultipartFile file) {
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

        ProcessedImage processed = imageProcessingService.process(inputBytes);
        MediaAsset asset = mediaAssetService.reserve(user.getId(), null, processed);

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
}
