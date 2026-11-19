package com.chronicles.controller;

import com.chronicles.domain.User;
import com.chronicles.media.AdminImageRemovalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/images")
@RequiredArgsConstructor
@Tag(name = "Admin Media", description = "Endpoints administrativos para gerenciamento de mídias do sistema")
@SecurityRequirement(name = "bearerAuth")
public class AdminMediaController {

    private final AdminImageRemovalService adminImageRemovalService;

    @DeleteMapping("/{key}")
    @Operation(summary = "Remove qualquer imagem por chave com auditoria (apenas administradores)")
    public ResponseEntity<Void> removeByKey(
            @PathVariable String key,
            @AuthenticationPrincipal User user
    ) {
        adminImageRemovalService.removeByKey(key, user);
        return ResponseEntity.noContent().build();
    }
}
