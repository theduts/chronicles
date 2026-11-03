package com.chronicles.controller;

import com.chronicles.domain.User;
import com.chronicles.dto.upload.ImportImageFromUrlRequest;
import com.chronicles.dto.upload.UploadImageResponse;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.MediaUploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/uploads")
@RequiredArgsConstructor
@Tag(name = "Uploads", description = "Endpoints para gerenciamento e upload de arquivos de mídia")
public class UploadController {

    private final MediaUploadService mediaUploadService;
    private final MediaAssetService mediaAssetService;

    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload de imagem", description = "Envia uma imagem de até 5MB para processamento e armazenamento.")
    public ResponseEntity<UploadImageResponse> uploadImage(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "campaignId", required = false) UUID campaignId,
            @AuthenticationPrincipal User user) {
        UploadImageResponse response = mediaUploadService.upload(user, campaignId, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping(value = "/images/from-url", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Importar imagem por URL", description = "Importa uma imagem pública de até 5MB a partir de uma URL informada.")
    public ResponseEntity<UploadImageResponse> importImageFromUrl(
            @Valid @RequestBody ImportImageFromUrlRequest request,
            @AuthenticationPrincipal User user) {
        UploadImageResponse response = mediaUploadService.importFromUrl(user, request.url(), request.campaignId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/images/{key}")
    @Operation(summary = "Excluir imagem", description = "Exclui um arquivo de imagem pelo storage key.")
    public ResponseEntity<Void> deleteImage(
            @PathVariable("key") String key,
            @AuthenticationPrincipal User user) {
        mediaAssetService.delete(key, user);
        return ResponseEntity.noContent().build();
    }
}
