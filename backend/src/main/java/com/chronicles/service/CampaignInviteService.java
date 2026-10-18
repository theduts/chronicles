package com.chronicles.service;

import com.chronicles.domain.*;
import com.chronicles.dto.invite.InviteSentResponse;
import com.chronicles.dto.invite.ReceivedInviteResponse;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CampaignInviteService {

    public static final Duration INVITE_TTL = Duration.ofHours(24);

    private final CampaignRepository campaignRepository;
    private final CampaignPlayerRepository campaignPlayerRepository;
    private final CampaignInviteRepository campaignInviteRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    /**
     * Convida um usuário por e-mail. A resposta é sempre a mesma (uniforme) para e-mail cadastrado,
     * inexistente ou já convidado, para não revelar se uma conta existe (FR-INV-01).
     */
    @Transactional
    public InviteSentResponse invite(UUID campaignId, String rawEmail, User actor) {
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!campaign.getDm().getId().equals(actor.getId()) && actor.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre pode convidar jogadores");
        }

        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        Optional<User> target = userRepository.findByEmail(email);
        if (target.isEmpty()) {
            return InviteSentResponse.uniform();
        }
        User invitee = target.get();

        if (campaign.getDm().getId().equals(invitee.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Você é o Mestre desta campanha e já faz parte da mesa.");
        }

        if (campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, invitee.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este usuário já é jogador da campanha.");
        }

        Instant now = clock.instant();
        Optional<CampaignInvite> pending = campaignInviteRepository
                .findFirstByCampaignIdAndInviteeIdAndStatus(campaignId, invitee.getId(), CampaignInviteStatus.PENDING);
        if (pending.isPresent() && pending.get().getCreatedAt().plus(INVITE_TTL).isAfter(now)) {
            return InviteSentResponse.uniform();
        }

        campaignInviteRepository.save(CampaignInvite.builder()
                .campaign(campaign)
                .invitee(invitee)
                .invitedBy(actor)
                .status(CampaignInviteStatus.PENDING)
                .createdAt(now)
                .build());

        return InviteSentResponse.uniform();
    }

    @Transactional(readOnly = true)
    public List<ReceivedInviteResponse> getReceivedInvites(User user) {
        Instant cutoff = clock.instant().minus(INVITE_TTL);
        return campaignInviteRepository
                .findAllByInviteeIdAndStatusAndCreatedAtAfterOrderByCreatedAtDesc(
                        user.getId(), CampaignInviteStatus.PENDING, cutoff)
                .stream()
                .map(invite -> ReceivedInviteResponse.builder()
                        .id(invite.getId())
                        .campaignId(invite.getCampaign().getId())
                        .campaignName(invite.getCampaign().getName())
                        .dmName(invite.getCampaign().getDm().getDisplayName())
                        .createdAt(invite.getCreatedAt())
                        .expiresAt(invite.getCreatedAt().plus(INVITE_TTL))
                        .build())
                .toList();
    }

    @Transactional
    public void accept(UUID inviteId, User user) {
        CampaignInvite invite = campaignInviteRepository.findByIdAndInviteeId(inviteId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Convite não encontrado"));

        if (invite.getStatus() != CampaignInviteStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este convite não está mais disponível.");
        }

        Instant now = clock.instant();
        if (!invite.getCreatedAt().plus(INVITE_TTL).isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.GONE,
                    "Este convite expirou. Peça ao Mestre para convidar você de novo.");
        }

        enrollPlayer(invite.getCampaign(), user);

        invite.setStatus(CampaignInviteStatus.ACCEPTED);
        invite.setRespondedAt(now);
        campaignInviteRepository.save(invite);
    }

    @Transactional
    public void decline(UUID inviteId, User user) {
        CampaignInvite invite = campaignInviteRepository.findByIdAndInviteeId(inviteId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Convite não encontrado"));

        if (invite.getStatus() != CampaignInviteStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este convite não está mais disponível.");
        }

        invite.setStatus(CampaignInviteStatus.DECLINED);
        invite.setRespondedAt(clock.instant());
        campaignInviteRepository.save(invite);
    }

    /**
     * Rotina única de inscrição, compartilhada pelo aceite do convite e pelo ingresso por código.
     */
    @Transactional
    public void enrollPlayer(Campaign campaign, User user) {
        if (campaignPlayerRepository.existsByCampaignIdAndUserId(campaign.getId(), user.getId())) {
            return;
        }

        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(campaign.getId(), user.getId()))
                .campaign(campaign)
                .user(user)
                .build());
    }
}
