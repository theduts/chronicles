package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Character;
import com.chronicles.domain.Role;
import com.chronicles.domain.ReviewTicketStatus;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.dto.character.CharacterResponse;
import com.chronicles.mapper.CharacterMapper;
import com.chronicles.media.ImageScope;
import com.chronicles.media.StoredImageRefService;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.chronicles.domain.NotificationType;

@Service
@RequiredArgsConstructor
public class CharacterService {

    private static final Map<Integer, Integer> XP_BY_LEVEL = Map.ofEntries(
            Map.entry(1, 0),
            Map.entry(2, 5),
            Map.entry(3, 15),
            Map.entry(4, 30),
            Map.entry(5, 50),
            Map.entry(6, 80),
            Map.entry(7, 120),
            Map.entry(8, 180),
            Map.entry(9, 250),
            Map.entry(10, 400),
            Map.entry(11, 550),
            Map.entry(12, 800),
            Map.entry(13, 1100),
            Map.entry(14, 1600),
            Map.entry(15, 2200)
    );

    private final CharacterRepository characterRepository;
    private final CampaignRepository campaignRepository;
    private final CampaignPlayerRepository campaignPlayerRepository;
    private final CharacterMapper characterMapper;
    private final ObjectMapper objectMapper;
    private final ReviewTicketService reviewTicketService;
    private final StoredImageRefService storedImageRefService;
    private final AdminAuditLogger adminAuditLogger;
    private final NotificationService notificationService;

    @Transactional(readOnly = true)
    public List<CharacterResponse> getCharactersForUser(User user) {
        return getCharactersForUser(user, null);
    }

    @Transactional(readOnly = true)
    public List<CharacterResponse> getCharactersForUser(User user, String role) {
        List<Character> characters;
        if ("dm".equalsIgnoreCase(role) || "mestre".equalsIgnoreCase(role)) {
            characters = characterRepository.findAllForDm(user.getId());
        } else {
            // Default: player sees only their own characters
            characters = characterRepository.findAllByUserId(user.getId());
        }

        return characters.stream()
                .map(characterMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public CharacterResponse getCharacterById(UUID id, User user) {
        Character character = characterRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        boolean isOwner = character.getUser().getId().equals(user.getId());
        boolean isAdmin = user.getRole() == Role.ROLE_ADMIN;
        boolean isDm = character.getCampaignId() != null && campaignRepository.existsByIdAndDmId(character.getCampaignId(), user.getId());

        if (!isOwner && !isAdmin && !isDm) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Acesso não autorizado a este personagem");
        }

        return characterMapper.toResponse(character);
    }

    @Transactional
    public CharacterResponse createCharacter(CharacterRequest request, User user) {
        assertCanLinkCampaign(request.getCampaignId(), user);
        CharacterSheet sheet = characterMapper.extractSheet(request);

        String resolvedPortrait = storedImageRefService.resolve(
                request.getPortraitUrl(),
                null,
                ImageScope.personal(user.getId())
        );

        Character character = Character.builder()
                .user(user)
                .campaignId(request.getCampaignId())
                .name(request.getName().trim())
                .race(request.getRace())
                .classKit(request.getClassKit())
                .currentLevel(request.getLevel() != null ? request.getLevel() : 1)
                .xp(request.getXp() != null ? request.getXp() : 0)
                .portraitUrl(resolvedPortrait)
                .isPendingReview(false)
                .sheet(sheet)
                .build();

        Character saved = characterRepository.save(character);
        return characterMapper.toResponse(saved);
    }

    @Transactional
    public CharacterResponse updateCharacter(UUID id, CharacterRequest request, User user) {
        Character character = characterRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (!character.getUser().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o proprietário pode alterar a ficha");
        }

        assertCanLinkCampaign(request.getCampaignId(), user);
        // Trocar ou remover a campanha com análise pendente deixaria o ticket sem Mestre para decidir (FR-INV-09).
        if (!Objects.equals(character.getCampaignId(), request.getCampaignId()) && hasPendingReview(character)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Há uma análise pendente; aguarde a decisão do Mestre antes de trocar a campanha.");
        }

        character.setName(request.getName().trim());
        character.setRace(request.getRace());
        character.setClassKit(request.getClassKit());
        if (request.getLevel() != null) character.setCurrentLevel(request.getLevel());
        if (request.getXp() != null) character.setXp(request.getXp());
        character.setCampaignId(request.getCampaignId());

        CharacterSheet updatedSheet = characterMapper.extractSheet(request);
        character.setSheet(updatedSheet);

        Character saved = characterRepository.save(character);
        return characterMapper.toResponse(saved);
    }

    @Transactional
    public CharacterResponse updatePortrait(UUID id, String key, User user) {
        Character character = characterRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (!character.getUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Só o dono do personagem pode trocar o retrato.");
        }

        String resolvedKey = storedImageRefService.resolve(
                key,
                character.getPortraitUrl(),
                ImageScope.personal(character.getUser().getId())
        );

        character.setPortraitUrl(resolvedKey);
        Character saved = characterRepository.save(character);
        return characterMapper.toResponse(saved);
    }

    @Transactional
    public void removePortrait(UUID id, User actor) {
        com.chronicles.repository.CharacterOwnership ownership = characterRepository.findOwnershipById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        Character character;
        UUID campaignId = ownership.getCampaignId();

        if (ownership.getUserId().equals(actor.getId()) || actor.getRole() == Role.ROLE_ADMIN) {
            character = characterRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));
        } else {
            // Caminho do Mestre (D-05, D-06): a trava da campanha vem antes da trava do personagem (ordem campanha -> personagem -> asset)
            if (campaignId == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado");
            }
            Campaign campaign = campaignRepository.findByIdForUpdate(campaignId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

            if (campaign.getDm() == null || !campaign.getDm().getId().equals(actor.getId())) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado");
            }

            character = characterRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

            if (character.getCampaignId() == null || !character.getCampaignId().equals(campaignId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado");
            }
        }

        String key = character.getPortraitUrl();
        if (key == null) {
            return;
        }

        storedImageRefService.resolve(null, key, ImageScope.personal(character.getUser().getId()));
        character.setPortraitUrl(null);
        characterRepository.save(character);

        if (!ownership.getUserId().equals(actor.getId())) {
            notificationService.notify(NotificationType.PORTRAIT_REMOVED, ownership.getUserId(), actor.getId(), character.getCampaignId(), id);
            if (actor.getRole() == Role.ROLE_ADMIN) {
                adminAuditLogger.logImageRemoval(
                        "PORTRAIT_REMOVE_ADMIN",
                        actor,
                        "character",
                        id,
                        character.getCampaignId(),
                        character.getUser().getId(),
                        key
                );
            } else {
                adminAuditLogger.logImageRemoval(
                        "PORTRAIT_REMOVE_DM",
                        actor,
                        "character",
                        id,
                        campaignId,
                        character.getUser().getId(),
                        key
                );
            }
        }
    }

    @Transactional
    public void deleteCharacter(UUID id, User user) {
        com.chronicles.repository.CharacterOwnership ownership = characterRepository.findOwnershipById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (!ownership.getUserId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o proprietário pode remover o personagem");
        }

        if (ownership.getCampaignId() != null) {
            campaignRepository.findByIdForUpdate(ownership.getCampaignId());
        }

        Character character = characterRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        String portraitKey = character.getPortraitUrl();
        if (portraitKey != null && !portraitKey.isBlank()) {
            storedImageRefService.release(portraitKey);
            if (user.getRole() == Role.ROLE_ADMIN && !character.getUser().getId().equals(user.getId())) {
                adminAuditLogger.logImageRemoval(
                        "CHARACTER_DELETE_ADMIN",
                        user,
                        "character",
                        character.getId(),
                        character.getCampaignId(),
                        character.getUser().getId(),
                        portraitKey
                );
            }
        }

        characterRepository.delete(character);
    }

    @Transactional
    public CharacterResponse submitForReview(UUID id, CharacterRequest request, User user) {
        Character character = characterRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (!character.getUser().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o proprietário pode submeter para revisão");
        }

        assertCanLinkCampaign(request.getCampaignId(), user);

        // Sem campanha não há Mestre para analisar: o ticket ficaria órfão (FR-INV-09).
        if (character.getCampaignId() == null && request.getCampaignId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Vincule o personagem a uma campanha antes de pedir análise.");
        }
        if (request.getCampaignId() != null
                && !Objects.equals(character.getCampaignId(), request.getCampaignId())
                && hasPendingReview(character)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Há uma análise pendente; aguarde a decisão do Mestre antes de trocar a campanha.");
        }

        if (request.getCampaignId() != null) {
            character.setCampaignId(request.getCampaignId());
        }

        CharacterSheet proposed = characterMapper.extractSheet(request);
        reviewTicketService.openTicket(character, proposed, user);
        character.setProposedSheet(proposed);
        character.setIsPendingReview(true);

        Character saved = characterRepository.save(character);
        return characterMapper.toResponse(saved);
    }

    private static boolean hasPendingReview(Character character) {
        return Boolean.TRUE.equals(character.getIsPendingReview()) || character.getProposedSheet() != null;
    }

    /**
     * D-25: o usuário só pode vincular o personagem a uma campanha da qual participa
     * (Mestre ou jogador inscrito); ROLE_ADMIN é liberado. Impede que um jogador removido
     * ou que saiu religue o personagem à campanha antiga.
     */
    private void assertCanLinkCampaign(UUID campaignId, User user) {
        if (campaignId == null) {
            return;
        }
        // A existência vem antes do atalho de admin: id desconhecido é 404, não 500 por violação de FK.
        // Trava a campanha, como removePlayer e leaveCampaign: sem isso a remoção do jogador podia confirmar entre
        // esta checagem e o flush do vínculo, e o personagem ficava ligado a uma campanha da qual o dono saiu (WR-03).
        // A ordem é sempre campanha primeiro, personagens depois. A checagem de participação abaixo roda já com a trava.
        Campaign campaign = campaignRepository.findByIdForUpdate(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));
        if (user.getRole() == Role.ROLE_ADMIN) {
            return;
        }
        boolean isDm = campaign.getDm().getId().equals(user.getId());
        if (!isDm && !campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Você não participa desta campanha");
        }
    }

    /** Evolui um personagem já atrelado à campanha do Mestre e nunca atrela personagem a campanha (CR-01, D-25). */
    @Transactional
    public CharacterResponse levelUpCharacter(UUID characterId, UUID routeCampaignId, CharacterRequest request, User user) {
        Character character = characterRepository.findById(characterId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (character.getCampaignId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Este personagem não está atrelado a nenhuma campanha");
        }
        if (routeCampaignId != null && !routeCampaignId.equals(character.getCampaignId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Este personagem não pertence a esta campanha");
        }

        Campaign campaign = campaignRepository.findById(character.getCampaignId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!campaign.getDm().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre da campanha em que o personagem está atrelado pode evoluir o personagem");
        }

        if (character.getCurrentLevel() >= 15) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O personagem já atingiu o nível máximo (15)");
        }

        int nextLevel = character.getCurrentLevel() + 1;
        int reqXp = XP_BY_LEVEL.getOrDefault(nextLevel, 0);
        int currentXp = character.getXp() != null ? character.getXp() : 0;
        if (request != null && request.getXp() != null) {
            currentXp = Math.max(currentXp, request.getXp());
        }
        int updatedXp = Math.max(currentXp, reqXp);

        // Snapshot current level sheet for rollback capability
        if (character.getSheet() != null) {
            try {
                CharacterSheet snapshot = objectMapper.readValue(
                        objectMapper.writeValueAsString(character.getSheet()),
                        CharacterSheet.class
                );
                character.setSheetLastLevel(snapshot);
            } catch (Exception e) {
                character.setSheetLastLevel(character.getSheet());
            }
        }

        if (request != null) {
            CharacterSheet sheet = characterMapper.extractSheet(request);
            sheet.setLevel(nextLevel);
            sheet.setXp(updatedXp);
            character.setSheet(sheet);
            if (request.getName() != null && !request.getName().isBlank()) {
                character.setName(request.getName().trim());
            }
            if (request.getRace() != null) character.setRace(request.getRace());
            if (request.getClassKit() != null) character.setClassKit(request.getClassKit());
        } else {
            CharacterSheet sheet = character.getSheet();
            if (sheet != null) {
                sheet.setLevel(nextLevel);
                sheet.setXp(updatedXp);
            }
        }

        character.setCurrentLevel(nextLevel);
        character.setXp(updatedXp);
        character.setIsPendingReview(false);
        character.setProposedSheet(null);
        reviewTicketService.resolvePending(character.getId(), ReviewTicketStatus.APPROVED, user, null);

        Character saved = characterRepository.save(character);
        return characterMapper.toResponse(saved);
    }
}

