package com.chronicles.controller;

import com.chronicles.domain.User;
import com.chronicles.dto.campaign.CampaignResponse;
import com.chronicles.dto.campaign.DetachPreviewItem;
import com.chronicles.service.CampaignService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/campaigns")
@RequiredArgsConstructor
@Tag(name = "Campaign Membership", description = "Endpoints para sair da campanha, remover jogadores e regenerar o código de convite")
@SecurityRequirement(name = "bearerAuth")
public class CampaignMembershipController {

    private final CampaignService campaignService;

    @DeleteMapping("/{id}/players/me")
    @Operation(summary = "Sair da campanha", description = "O jogador sai da campanha; os personagens dele ficam sem campanha. O Mestre não pode sair.")
    public ResponseEntity<Void> leave(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        campaignService.leaveCampaign(id, user);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/players/{userId}")
    @Operation(summary = "Remover jogador", description = "O Mestre (ou admin) remove um jogador; os personagens dele ficam sem campanha e o código de convite é trocado.")
    public ResponseEntity<Void> removePlayer(
            @PathVariable UUID id,
            @PathVariable UUID userId,
            @AuthenticationPrincipal User user
    ) {
        campaignService.removePlayer(id, userId, user);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/detach-preview")
    @Operation(summary = "Prévia dos personagens afetados", description = "Lista os personagens que ficariam sem campanha ao sair, remover um jogador ou excluir a campanha. Sem userId: todos (Mestre/admin); com userId: os desse jogador.")
    public ResponseEntity<List<DetachPreviewItem>> detachPreview(
            @PathVariable UUID id,
            @RequestParam(required = false) UUID userId,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(campaignService.getDetachPreview(id, userId, user));
    }

    @PostMapping("/{id}/invite-code/regenerate")
    @Operation(summary = "Regenerar código de convite", description = "Gera um novo código de convite; o código antigo deixa de funcionar.")
    public ResponseEntity<CampaignResponse> regenerateInviteCode(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(campaignService.regenerateInviteCode(id, user));
    }
}
