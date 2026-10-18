package com.chronicles.controller;

import com.chronicles.domain.User;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.dto.invite.InviteSentResponse;
import com.chronicles.dto.invite.PendingInviteResponse;
import com.chronicles.dto.invite.ReceivedInviteResponse;
import com.chronicles.service.CampaignInviteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "Invites", description = "Endpoints para convidar jogadores por e-mail e responder aos convites recebidos")
@SecurityRequirement(name = "bearerAuth")
public class CampaignInviteController {

    private final CampaignInviteService campaignInviteService;

    @PostMapping("/campaigns/{campaignId}/invites")
    @Operation(summary = "Convidar jogador por e-mail", description = "O Mestre convida um usuário por e-mail. A resposta é sempre a mesma, exista ou não o e-mail.")
    public ResponseEntity<InviteSentResponse> invite(
            @PathVariable UUID campaignId,
            @Valid @RequestBody InviteRequest request,
            @AuthenticationPrincipal User user
    ) {
        try {
            return ResponseEntity.ok(campaignInviteService.invite(campaignId, request.getEmail(), user));
        } catch (DataIntegrityViolationException e) {
            // Corrida: outro request criou o mesmo PENDING ao mesmo tempo; o resultado é o de "já pendente".
            return ResponseEntity.ok(InviteSentResponse.uniform());
        }
    }

    @GetMapping("/campaigns/{campaignId}/invites")
    @Operation(summary = "Listar convites pendentes da campanha", description = "O Mestre (ou admin) vê os convites pendentes e ainda válidos, do mais recente ao mais antigo.")
    public ResponseEntity<List<PendingInviteResponse>> getPendingInvites(
            @PathVariable UUID campaignId,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(campaignInviteService.getPendingInvites(campaignId, user));
    }

    @DeleteMapping("/campaigns/{campaignId}/invites/{inviteId}")
    @Operation(summary = "Cancelar convite pendente", description = "O Mestre (ou admin) cancela um convite que ainda está pendente.")
    public ResponseEntity<Void> cancel(
            @PathVariable UUID campaignId,
            @PathVariable UUID inviteId,
            @AuthenticationPrincipal User user
    ) {
        campaignInviteService.cancel(campaignId, inviteId, user);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/invites")
    @Operation(summary = "Listar convites recebidos", description = "Retorna os convites pendentes e ainda válidos do usuário, do mais recente ao mais antigo.")
    public ResponseEntity<List<ReceivedInviteResponse>> getReceivedInvites(@AuthenticationPrincipal User user) {
        return ResponseEntity.ok(campaignInviteService.getReceivedInvites(user));
    }

    @PostMapping("/invites/{inviteId}/accept")
    @Operation(summary = "Aceitar convite", description = "O convidado aceita o convite e passa a ser jogador da campanha.")
    public ResponseEntity<Void> accept(
            @PathVariable UUID inviteId,
            @AuthenticationPrincipal User user
    ) {
        campaignInviteService.accept(inviteId, user);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invites/{inviteId}/decline")
    @Operation(summary = "Recusar convite", description = "O convidado recusa o convite, sem necessidade de confirmação.")
    public ResponseEntity<Void> decline(
            @PathVariable UUID inviteId,
            @AuthenticationPrincipal User user
    ) {
        campaignInviteService.decline(inviteId, user);
        return ResponseEntity.noContent().build();
    }
}
