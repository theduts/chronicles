package com.chronicles.controller;

import com.chronicles.domain.User;
import com.chronicles.dto.upload.UploadImageResponse;
import com.chronicles.media.MediaUploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/uploads")
@RequiredArgsConstructor
@Tag(name = "Uploads", description = "Endpoints para gerenciamento e upload de arquivos de mídia")
public class UploadController {

    private final MediaUploadService mediaUploadService;

    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload de imagem", description = "Envia uma imagem de até 5MB para processamento e armazenamento.")
    public ResponseEntity<UploadImageResponse> uploadImage(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal User user) {
        UploadImageResponse response = mediaUploadService.upload(user, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
