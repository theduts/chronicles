package com.chronicles.controller;

import com.chronicles.domain.User;
import com.chronicles.dto.character.CharacterCampaignLinkRequest;
import com.chronicles.dto.character.CharacterLiveStatsRequest;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.dto.character.CharacterResponse;
import com.chronicles.dto.character.PortraitRequest;
import com.chronicles.service.CharacterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/characters")
@RequiredArgsConstructor
@Tag(name = "Characters", description = "Endpoints para gerenciamento de fichas de personagens Daemon")
@SecurityRequirement(name = "bearerAuth")
public class CharacterController {

    private final CharacterService characterService;

    @GetMapping
    @Operation(summary = "Listar personagens do usuário", description = "Retorna todos os personagens pertencentes ao usuário autenticado ou vinculados às suas campanhas dependendo da role.")
    public ResponseEntity<List<CharacterResponse>> getMyCharacters(
            @RequestParam(required = false) String role,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(characterService.getCharactersForUser(user, role));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obter personagem por ID", description = "Retorna os detalhes completos da ficha de um personagem.")
    public ResponseEntity<CharacterResponse> getCharacterById(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(characterService.getCharacterById(id, user));
    }

    @PostMapping
    @Operation(summary = "Criar novo personagem", description = "Cria uma nova ficha de personagem para o usuário autenticado.")
    public ResponseEntity<CharacterResponse> createCharacter(
            @Valid @RequestBody CharacterRequest request,
            @AuthenticationPrincipal User user
    ) {
        CharacterResponse response = characterService.createCharacter(request, user);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Atualizar personagem", description = "Atualiza os dados e a ficha do personagem existente.")
    public ResponseEntity<CharacterResponse> updateCharacter(
            @PathVariable UUID id,
            @Valid @RequestBody CharacterRequest request,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(characterService.updateCharacter(id, request, user));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Excluir personagem", description = "Remove permanentemente a ficha do personagem.")
    public ResponseEntity<Void> deleteCharacter(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        characterService.deleteCharacter(id, user);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/submit-review")
    @Operation(summary = "Submeter para revisão do Mestre", description = "Submete alterações de evolução da ficha para aprovação do Mestre.")
    public ResponseEntity<CharacterResponse> submitForReview(
            @PathVariable UUID id,
            @Valid @RequestBody CharacterRequest request,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(characterService.submitForReview(id, request, user));
    }

    @PostMapping("/{id}/level-up")
    @Operation(summary = "Evoluir nível do personagem pelo Mestre", description = "Permite que apenas o Mestre da campanha em que o personagem está atrelado aprove/execute a evolução de nível.")
    public ResponseEntity<CharacterResponse> levelUpCharacter(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) CharacterRequest request,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(characterService.levelUpCharacter(id, null, request, user));
    }

    @PutMapping("/{id}/portrait")
    @Operation(summary = "Atualizar retrato do personagem", description = "Permite que apenas o dono do personagem atualize a imagem de retrato.")
    public ResponseEntity<CharacterResponse> updatePortrait(
            @PathVariable UUID id,
            @Valid @RequestBody PortraitRequest request,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(characterService.updatePortrait(id, request.getPortraitUrl(), user));
    }

    @DeleteMapping("/{id}/portrait")
    @Operation(summary = "Remover retrato do personagem", description = "Permite que o dono, o Mestre vinculado ou administradores removam o retrato do personagem.")
    public ResponseEntity<Void> removePortrait(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        characterService.removePortrait(id, user);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/live-stats")
    @Operation(summary = "Atualizar atributos vitais (dano/gasto) e tesouro", description = "Atualiza diretamente os campos de edição livre da ficha sem entrar no fluxo de revisão do Mestre.")
    public ResponseEntity<CharacterResponse> updateLiveStats(
            @PathVariable UUID id,
            @Valid @RequestBody CharacterLiveStatsRequest request,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(characterService.updateLiveStats(id, request, user));
    }

    @PatchMapping("/{id}/campaign")
    @Operation(summary = "Vincular ou desvincular personagem de uma campanha", description = "Desvincula livremente (campaignId = null) ou solicita entrada na campanha (sujeita à aprovação inicial do Mestre, exceto quando o dono é o próprio Mestre da campanha ou administrador).")
    public ResponseEntity<CharacterResponse> updateCharacterCampaign(
            @PathVariable UUID id,
            @RequestBody(required = false) CharacterCampaignLinkRequest request,
            @AuthenticationPrincipal User user
    ) {
        UUID campaignId = request != null ? request.getCampaignId() : null;
        return ResponseEntity.ok(characterService.updateCharacterCampaign(id, campaignId, user));
    }
}
