package com.chronicles.service;

import com.chronicles.domain.*;
import com.chronicles.domain.Character;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.campaign.CampaignRequest;
import com.chronicles.dto.campaign.CampaignResponse;
import com.chronicles.dto.campaign.DetachPreviewItem;
import com.chronicles.dto.campaign.PlayerSummary;
import com.chronicles.dto.character.CharacterResponse;
import com.chronicles.mapper.CharacterMapper;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.chronicles.domain.NotificationType;

@Service
@RequiredArgsConstructor
public class CampaignService {

    static final int MAX_CAMPAIGNS_PER_DM = 5;

    /** Feedback de sistema gravado nos pedidos de análise descartados quando o personagem fica sem campanha. */
    public static final String DETACH_TICKET_FEEDBACK = "Pedido descartado: o personagem ficou sem campanha.";

    private final CampaignRepository campaignRepository;
    private final CampaignPlayerRepository campaignPlayerRepository;
    private final CharacterRepository characterRepository;
    private final CharacterMapper characterMapper;
    private final ReviewTicketService reviewTicketService;
    private final CharacterBaselineService characterBaselineService;
    private final CampaignInviteService campaignInviteService;
    private final UserRepository userRepository;
    private final AdminAuditLogger adminAuditLogger;
    private final com.chronicles.media.MediaAssetService mediaAssetService;
    private final com.chronicles.media.StoredImageRefService storedImageRefService;
    private final com.chronicles.media.MediaUrlBuilder mediaUrlBuilder;
    private final NotificationService notificationService;

    @Transactional(readOnly = true)
    public List<CampaignResponse> getCampaignsForUser(User user) {
        return getCampaignsForUser(user, null);
    }

    @Transactional(readOnly = true)
    public List<CampaignResponse> getCampaignsForUser(User user, String role) {
        List<Campaign> campaigns;
        if ("dm".equalsIgnoreCase(role) || "mestre".equalsIgnoreCase(role)) {
            campaigns = campaignRepository.findAllByDmId(user.getId());
        } else if ("player".equalsIgnoreCase(role) || "jogador".equalsIgnoreCase(role)) {
            campaigns = campaignRepository.findAllByPlayerUserId(user.getId());
        } else {
            campaigns = campaignRepository.findAllForUser(user.getId());
        }

        return campaigns.stream()
                .map(c -> toResponse(c, user))
                .toList();
    }

    @Transactional(readOnly = true)
    public CampaignResponse getCampaignById(UUID id, User user) {
        Campaign campaign = campaignRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        boolean isDm = campaign.getDm().getId().equals(user.getId());
        boolean isPlayer = campaignPlayerRepository.existsByCampaignIdAndUserId(id, user.getId());

        if (!isDm && !isPlayer && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Você não participa desta campanha");
        }

        return toResponse(campaign, user);
    }

    @Transactional
    public CampaignResponse createCampaign(CampaignRequest request, User user) {
        if (user.getRole() != Role.ROLE_ADMIN
                && campaignRepository.countByDmId(user.getId()) >= MAX_CAMPAIGNS_PER_DM) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Limite de " + MAX_CAMPAIGNS_PER_DM + " campanhas por Mestre atingido. Exclua uma campanha para criar outra.");
        }

        if (request.getIlustracao() != null && !request.getIlustracao().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Envie a ilustração depois de criar a campanha.");
        }

        String inviteCode = generateUniqueInviteCode();

        Campaign campaign = Campaign.builder()
                .dm(user)
                .name(request.getName().trim())
                .subtitle(request.getSubtitulo())
                .universe(request.getUniverso())
                .currentAct(request.getCurrentAct() != null ? request.getCurrentAct() : "Ato I")
                .lore(request.getLore())
                .illustrationUrl(null)
                .inviteCode(inviteCode)
                .isActive(true)
                .build();

        Campaign saved = campaignRepository.save(campaign);
        return toResponse(saved, user);
    }

    @Transactional
    public CampaignResponse updateCampaign(UUID id, CampaignRequest request, User user) {
        Campaign campaign = campaignRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!campaign.getDm().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre pode alterar a campanha");
        }

        String previous = campaign.getIllustrationUrl();
        String resolvedIllustration = storedImageRefService.resolve(
                request.getIlustracao(),
                previous,
                com.chronicles.media.ImageScope.campaign(id)
        );

        campaign.setName(request.getName().trim());
        campaign.setSubtitle(request.getSubtitulo());
        campaign.setUniverse(request.getUniverso());
        if (request.getCurrentAct() != null) campaign.setCurrentAct(request.getCurrentAct());
        campaign.setLore(request.getLore());
        campaign.setIllustrationUrl(resolvedIllustration);

        if (previous != null && !previous.equals(resolvedIllustration)) {
            adminAuditLogger.logImageRemovalIfForeignAdmin(
                    "ENTITY_IMAGE_REMOVE_ADMIN",
                    user,
                    campaign,
                    "campaign",
                    id,
                    previous
            );
        }

        Campaign saved = campaignRepository.save(campaign);
        return toResponse(saved, user);
    }

    @Transactional
    public CampaignResponse updateCampaignLore(UUID id, String lore, User user) {
        Campaign campaign = campaignRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!campaign.getDm().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre pode alterar a história da campanha");
        }

        campaign.setLore(lore);
        Campaign saved = campaignRepository.save(campaign);
        return toResponse(saved, user);
    }

    @Transactional
    public void deleteCampaign(UUID id, User user) {
        Campaign campaign = campaignRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!campaign.getDm().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre pode excluir a campanha");
        }

        characterRepository.findAllByCampaignId(id)
                .forEach(c -> detachCharacterFromCampaign(c, user, false));

        mediaAssetService.deleteByCampaign(id);

        campaignRepository.delete(campaign);
    }

    /**
     * Torna o personagem avulso: grava o hash aprovado da campanha (quando já admitido e a campanha
     * não está sendo excluída), desvincula da campanha, descarta qualquer evolução em análise
     * e rejeita os pedidos de análise pendentes. Rotina única usada ao excluir a campanha,
     * ao jogador sair e ao jogador ser removido (FR-INV-09).
     */
    void detachCharacterFromCampaign(Character character, User actor) {
        detachCharacterFromCampaign(character, actor, true);
    }

    void detachCharacterFromCampaign(Character character, User actor, boolean recordBaseline) {
        if (recordBaseline
                && character.getCampaignId() != null
                && !Boolean.TRUE.equals(character.getIsCampaignEntryPending())) {
            characterBaselineService.recordApprovedBaseline(character, character.getCampaignId());
        }
        if (Boolean.TRUE.equals(character.getIsPendingReview())
                || character.getProposedSheet() != null
                || Boolean.TRUE.equals(character.getIsCampaignEntryPending())) {
            character.setProposedSheet(null);
            character.setIsPendingReview(false);
            character.setIsCampaignEntryPending(false);
        }
        reviewTicketService.resolvePending(character.getId(), ReviewTicketStatus.REJECTED, actor, DETACH_TICKET_FEEDBACK);
        character.setCampaignId(null);
        characterRepository.save(character);
    }

    /** Gera 12 caracteres hexadecimais maiúsculos (48 bits) que ainda não pertencem a nenhuma campanha. */
    String generateUniqueInviteCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            String code = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
            if (campaignRepository.findByInviteCode(code).isEmpty()) {
                return code;
            }
        }
        throw new IllegalStateException("Não foi possível gerar um código de convite único");
    }

    private boolean isDmOrAdmin(Campaign campaign, User actor) {
        return campaign.getDm().getId().equals(actor.getId()) || actor.getRole() == Role.ROLE_ADMIN;
    }

    /** Desvincula apenas os personagens do usuário na campanha, selecionados pelo UUID do dono. */
    private void detachCharactersOf(UUID campaignId, UUID ownerId, User actor) {
        characterRepository.findAllByCampaignId(campaignId).stream()
                .filter(c -> c.getUser() != null && ownerId.equals(c.getUser().getId()))
                .forEach(c -> detachCharacterFromCampaign(c, actor));
    }

    private void clearLastPlayerSession(UUID userId, UUID campaignId) {
        userRepository.findById(userId).ifPresent(u -> {
            if (campaignId.equals(u.getLastCampaignPlayerSession())) {
                u.setLastCampaignPlayerSession(null);
                userRepository.save(u);
            }
        });
    }

    @Transactional
    public void removePlayer(UUID campaignId, UUID targetUserId, User actor) {
        // Trava a campanha: a troca do código (FR-INV-10) não corre junto com um join pelo código antigo (WR-04).
        Campaign campaign = campaignRepository.findByIdForUpdate(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!isDmOrAdmin(campaign, actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre pode remover jogadores");
        }
        if (campaign.getDm().getId().equals(targetUserId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O Mestre não pode ser removido da campanha.");
        }
        if (!campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, targetUserId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Jogador não encontrado nesta campanha.");
        }

        detachCharactersOf(campaignId, targetUserId, actor);
        // Não toca em campaign.getPlayers(): a coleção tem orphanRemoval e conflitaria com a exclusão pelo repositório.
        campaignPlayerRepository.deleteById(new CampaignPlayerId(campaignId, targetUserId));
        notificationService.notify(NotificationType.PLAYER_REMOVED, targetUserId, actor.getId(), campaignId, null);

        // FR-INV-10: o código antigo morre na mesma transação, o removido não volta com ele.
        campaign.setInviteCode(generateUniqueInviteCode());
        campaignRepository.save(campaign);

        clearLastPlayerSession(targetUserId, campaignId);
        adminAuditLogger.logIfForeignAdmin("REMOVE_PLAYER", actor, campaign, targetUserId);
    }

    @Transactional
    public void leaveCampaign(UUID campaignId, User user) {
        // Trava a campanha como removePlayer: o vínculo de personagem (CharacterService) usa a mesma trava (WR-03).
        Campaign campaign = campaignRepository.findByIdForUpdate(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (campaign.getDm().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O Mestre não pode sair da própria campanha.");
        }
        if (!campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, user.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Você não participa desta campanha.");
        }

        detachCharactersOf(campaignId, user.getId(), user);
        campaignPlayerRepository.deleteById(new CampaignPlayerId(campaignId, user.getId()));
        notificationService.notify(NotificationType.PLAYER_LEFT, campaign.getDm().getId(), user.getId(), campaignId, null);
        clearLastPlayerSession(user.getId(), campaignId);
    }

    @Transactional
    public CampaignResponse regenerateInviteCode(UUID campaignId, User actor) {
        Campaign campaign = campaignRepository.findByIdForUpdate(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!isDmOrAdmin(campaign, actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre pode regenerar o código");
        }

        campaign.setInviteCode(generateUniqueInviteCode());
        Campaign saved = campaignRepository.save(campaign);
        adminAuditLogger.logIfForeignAdmin("REGENERATE_CODE", actor, saved, null);
        return toResponse(saved, actor);
    }

    /**
     * Prévia dos personagens que ficariam sem campanha (D-26, D-12): sem userId lista todos (Mestre/admin);
     * com o próprio userId lista os do ator (qualquer membro); com outro userId lista os dele (Mestre/admin).
     */
    @Transactional(readOnly = true)
    public List<DetachPreviewItem> getDetachPreview(UUID campaignId, UUID userId, User actor) {
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        boolean isManager = isDmOrAdmin(campaign, actor);
        ResponseStatusException forbidden =
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Você não pode consultar estes personagens");

        UUID ownerFilter;
        if (userId == null) {
            if (!isManager) throw forbidden;
            ownerFilter = null;
        } else if (userId.equals(actor.getId())) {
            boolean isMember = isManager
                    || campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, actor.getId());
            if (!isMember) throw forbidden;
            ownerFilter = userId;
        } else {
            if (!isManager) throw forbidden;
            ownerFilter = userId;
        }

        return characterRepository.findAllByCampaignId(campaignId).stream()
                .filter(c -> c.getUser() != null && (ownerFilter == null || ownerFilter.equals(c.getUser().getId())))
                .map(c -> DetachPreviewItem.builder()
                        .characterId(c.getId())
                        .name(c.getName())
                        .ownerId(c.getUser().getId())
                        .build())
                .sorted(Comparator
                        .comparing(DetachPreviewItem::getName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(DetachPreviewItem::getCharacterId))
                .toList();
    }

    @Transactional
    public CampaignResponse joinByInviteCode(String inviteCode, User user) {
        if (inviteCode == null || inviteCode.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Código de convite obrigatório");
        }

        // Já com trava de escrita: um código trocado por uma remoção concorrente não é mais aceito (WR-04).
        Campaign campaign = campaignRepository.findByInviteCodeForUpdate(inviteCode.trim().toUpperCase())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada com este código de convite"));

        if (campaign.getDm().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O criador da campanha já é o Mestre");
        }

        if (campaignPlayerRepository.existsByCampaignIdAndUserId(campaign.getId(), user.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Você já faz parte desta campanha");
        }

        campaignInviteService.enrollPlayer(campaign, user);

        // acceptPendingFor limpa o contexto de persistência (clearAutomatically): sem recarregar, o dm lazy da
        // campanha fica desanexado e toResponse lança LazyInitializationException fora de um teste @Transactional.
        Campaign enrolled = campaignRepository.findById(campaign.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        return toResponse(enrolled, user);
    }

    @Transactional
    public CharacterResponse approveCharacter(UUID campaignId, UUID characterId, User user, String dmFeedback) {
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!campaign.getDm().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre da campanha pode aprovar fichas");
        }

        Character character = characterRepository.findById(characterId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (character.getUser().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "O Mestre não pode aprovar ou rejeitar suas próprias fichas");
        }

        if (character.getCampaignId() == null || !character.getCampaignId().equals(campaignId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Este personagem não pertence a esta campanha");
        }

        if (!Boolean.TRUE.equals(character.getIsPendingReview()) || character.getProposedSheet() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Não há alterações pendentes de revisão para este personagem");
        }

        boolean wasEntry = Boolean.TRUE.equals(character.getIsCampaignEntryPending());

        // Snapshot current level sheet for rollback capability (only on edits of already-admitted sheets)
        if (!wasEntry) {
            character.setSheetLastLevel(character.getSheet());
        }

        // Apply proposed evolution / entering sheet
        CharacterSheet proposed = character.getProposedSheet();
        if (proposed != null) {
            if (proposed.getName() != null && !proposed.getName().isBlank()) {
                character.setName(proposed.getName().trim());
            }
            if (proposed.getRace() != null) character.setRace(proposed.getRace());
            if (proposed.getClassKit() != null) character.setClassKit(proposed.getClassKit());
            if (proposed.getLevel() != null) character.setCurrentLevel(proposed.getLevel());
            if (proposed.getXp() != null) character.setXp(proposed.getXp());

            character.setSheet(proposed);
            character.setProposedSheet(null);
        }
        character.setIsPendingReview(false);
        character.setIsCampaignEntryPending(false);
        reviewTicketService.resolvePending(characterId, ReviewTicketStatus.APPROVED, user, dmFeedback);

        Character saved = characterRepository.save(character);
        characterBaselineService.recordApprovedBaseline(saved, campaignId);
        notificationService.notify(NotificationType.REVIEW_APPROVED, character.getUser().getId(), user.getId(), campaignId, characterId);
        return characterMapper.toResponse(saved);
    }

    @Transactional
    public CharacterResponse rejectCharacter(UUID campaignId, UUID characterId, User user, String dmFeedback) {
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!campaign.getDm().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre da campanha pode rejeitar fichas");
        }

        Character character = characterRepository.findById(characterId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (character.getUser().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "O Mestre não pode aprovar ou rejeitar suas próprias fichas");
        }

        if (character.getCampaignId() == null || !character.getCampaignId().equals(campaignId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Este personagem não pertence a esta campanha");
        }

        if (!Boolean.TRUE.equals(character.getIsPendingReview())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Não há alterações pendentes de revisão para este personagem");
        }

        boolean wasEntry = Boolean.TRUE.equals(character.getIsCampaignEntryPending());

        // Discard proposed evolution; if this was a campaign entry request, return sheet to unlinked state
        character.setProposedSheet(null);
        character.setIsPendingReview(false);
        character.setIsCampaignEntryPending(false);
        if (wasEntry) {
            character.setCampaignId(null);
        }
        reviewTicketService.resolvePending(characterId, ReviewTicketStatus.REJECTED, user, dmFeedback);

        Character saved = characterRepository.save(character);
        notificationService.notify(NotificationType.REVIEW_REJECTED, character.getUser().getId(), user.getId(), campaignId, characterId);
        return characterMapper.toResponse(saved);
    }

    private CampaignResponse toResponse(Campaign campaign, User currentUser) {
        boolean isDm = campaign.getDm().getId().equals(currentUser.getId());
        // FR-INV-11 / D-03: only the campaign DM and admins receive player e-mails.
        boolean canSeeEmails = isDm || currentUser.getRole() == Role.ROLE_ADMIN;

        List<PlayerSummary> players = campaignPlayerRepository.findAllByCampaignId(campaign.getId()).stream()
                .sorted(Comparator
                        .comparing(CampaignPlayer::getJoinedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(cp -> cp.getUser().getId()))
                .map(cp -> PlayerSummary.builder()
                        .userId(cp.getUser().getId())
                        .name(cp.getUser().getDisplayName())
                        .email(canSeeEmails ? cp.getUser().getEmail() : null)
                        .build())
                .toList();

        String col = campaign.getIllustrationUrl();
        String illustrationKey = (col != null && com.chronicles.media.MediaAssetService.STORAGE_KEY_PATTERN.matcher(col).matches()) ? col : null;
        String publicUrl = mediaUrlBuilder.publicUrlOrNull(col);

        return CampaignResponse.builder()
                .id(campaign.getId())
                .name(campaign.getName())
                .dmName(campaign.getDm().getDisplayName())
                .dmId(campaign.getDm().getId())
                .players(players)
                .subtitulo(campaign.getSubtitle())
                .universo(campaign.getUniverse())
                .currentAct(campaign.getCurrentAct())
                .lore(campaign.getLore())
                .ilustracao(publicUrl)
                .illustrationKey(illustrationKey)
                .inviteCode(canSeeEmails ? campaign.getInviteCode() : null) // only the DM/admin may hand out the code (WR-01)
                .isDm(isDm)
                .build();
    }
}
