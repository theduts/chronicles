package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Character;
import com.chronicles.domain.CharacterReviewTicket;
import com.chronicles.domain.EntryIntegrityStatus;
import com.chronicles.domain.ReviewTicketStatus;
import com.chronicles.domain.ReviewTicketType;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.dto.review.ReviewTicketResponse;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterReviewTicketRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.chronicles.domain.NotificationType;

@Service
@RequiredArgsConstructor
public class ReviewTicketService {

    private final CharacterReviewTicketRepository ticketRepository;
    private final CampaignRepository campaignRepository;
    private final SheetDiffCalculator diffCalculator;
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    /**
     * Abre um ticket PENDING do tipo EDIT para a submissão. Se já existir um ticket pendente para o personagem,
     * ele é atualizado com o novo delta (reenvio) em vez de duplicado.
     */
    @Transactional
    public CharacterReviewTicket openTicket(Character character, CharacterSheet proposed, User player) {
        var changes = diffCalculator.diff(baselineSheet(character), proposed);
        return savePendingTicket(character, player, ReviewTicketType.EDIT, null, changes);
    }

    /**
     * Abre um ticket PENDING do tipo ENTRY para aprovação de entrada/reingresso de ficha em campanha.
     * Gera o diff completo a partir de uma ficha vazia para visualização pelo Mestre.
     */
    @Transactional
    public CharacterReviewTicket openEntryTicket(Character character, EntryIntegrityStatus entryIntegrity, User player) {
        var changes = diffCalculator.diff(new CharacterSheet(), baselineSheet(character));
        return savePendingTicket(character, player, ReviewTicketType.ENTRY, entryIntegrity, changes);
    }

    private CharacterReviewTicket savePendingTicket(
            Character character,
            User player,
            ReviewTicketType ticketType,
            EntryIntegrityStatus entryIntegrity,
            com.fasterxml.jackson.databind.JsonNode changes
    ) {
        CharacterReviewTicket ticket = ticketRepository
                .findByCharacterIdAndStatus(character.getId(), ReviewTicketStatus.PENDING)
                .stream().findFirst()
                .orElseGet(() -> CharacterReviewTicket.builder()
                        .character(character)
                        .player(character.getUser() != null ? character.getUser() : player)
                        .build());

        boolean isNew = ticket.getId() == null;
        ticket.setCampaignId(character.getCampaignId());
        ticket.setTicketType(ticketType);
        ticket.setEntryIntegrity(entryIntegrity);
        ticket.setChanges(changes);
        CharacterReviewTicket saved = ticketRepository.save(ticket);

        if (isNew && saved.getCampaignId() != null) {
            campaignRepository.findById(saved.getCampaignId()).ifPresent(campaign -> {
                UUID dmId = campaign.getDm() != null ? campaign.getDm().getId() : null;
                if (dmId != null) {
                    notificationService.notify(NotificationType.REVIEW_REQUESTED, dmId, saved.getPlayer().getId(), saved.getCampaignId(), saved.getId());
                }
            });
        }
        return saved;
    }

    /**
     * Ficha atual para comparação: o JSON da ficha completado com as colunas do personagem
     * (nome, raça, kit, nível, XP), que ficam fora do JSON e gerariam falsas adições.
     */
    CharacterSheet baselineSheet(Character character) {
        CharacterSheet base = character.getSheet() == null
                ? new CharacterSheet()
                : objectMapper.convertValue(character.getSheet(), CharacterSheet.class);
        if (character.getName() != null) base.setName(character.getName());
        if (character.getRace() != null) base.setRace(character.getRace());
        if (character.getClassKit() != null) base.setClassKit(character.getClassKit());
        if (character.getCurrentLevel() != null) base.setLevel(character.getCurrentLevel());
        if (character.getXp() != null) base.setXp(character.getXp());
        return base;
    }

    /** Fecha o ticket pendente do personagem (se houver) com a decisão do Mestre. */
    @Transactional
    public void resolvePending(UUID characterId, ReviewTicketStatus decision, User reviewer, String dmFeedback) {
        ticketRepository.findByCharacterIdAndStatus(characterId, ReviewTicketStatus.PENDING).forEach(ticket -> {
            ticket.setStatus(decision);
            ticket.setReviewer(reviewer);
            ticket.setDmFeedback(dmFeedback == null || dmFeedback.isBlank() ? null : dmFeedback.trim());
            ticket.setReviewedAt(Instant.now());
            ticketRepository.save(ticket);
            notificationService.markReviewRequestRead(ticket.getId());
        });
    }

    private Campaign assertCanViewTickets(UUID campaignId, User user) {
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!campaign.getDm().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre da campanha pode ver os pedidos de análise");
        }
        return campaign;
    }

    @Transactional(readOnly = true)
    public List<ReviewTicketResponse> getTicketsForCampaign(UUID campaignId, User user) {
        assertCanViewTickets(campaignId, user);
        return ticketRepository.findAllByCampaignIdOrderByCreatedAtDesc(campaignId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public com.chronicles.dto.review.PendingReviewCountResponse countPendingForCampaign(UUID campaignId, User user) {
        assertCanViewTickets(campaignId, user);
        long count = ticketRepository.countByCampaignIdAndStatus(campaignId, ReviewTicketStatus.PENDING);
        return new com.chronicles.dto.review.PendingReviewCountResponse(count);
    }

    @Transactional(readOnly = true)
    public List<ReviewTicketResponse> getTicketsForPlayer(User user) {
        return ticketRepository.findAllByPlayerIdOrderByCreatedAtDesc(user.getId()).stream()
                .map(this::toResponse)
                .toList();
    }

    private ReviewTicketResponse toResponse(CharacterReviewTicket t) {
        return ReviewTicketResponse.builder()
                .id(t.getId())
                .ticketNumber(t.getTicketNumber())
                .characterId(t.getCharacter().getId())
                .characterName(t.getCharacter().getName())
                .campaignId(t.getCampaignId())
                .playerId(t.getPlayer().getId())
                .playerName(t.getPlayer().getUsername())
                .reviewerId(t.getReviewer() != null ? t.getReviewer().getId() : null)
                .reviewerName(t.getReviewer() != null ? t.getReviewer().getUsername() : null)
                .status(t.getStatus())
                .ticketType(t.getTicketType() != null ? t.getTicketType() : ReviewTicketType.EDIT)
                .entryIntegrity(t.getEntryIntegrity())
                .changes(diffCalculator.relabelLegacyItemKeys(t.getChanges(),
                        t.getCharacter().getProposedSheet(),
                        t.getCharacter().getSheet(),
                        t.getCharacter().getSheetLastLevel()))
                .dmFeedback(t.getDmFeedback())
                .createdAt(t.getCreatedAt())
                .reviewedAt(t.getReviewedAt())
                .build();
    }
}
