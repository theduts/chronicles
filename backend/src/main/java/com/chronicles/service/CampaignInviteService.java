package com.chronicles.service;

import com.chronicles.domain.*;
import com.chronicles.dto.invite.InviteSentResponse;
import com.chronicles.dto.invite.PendingInviteResponse;
import com.chronicles.dto.invite.ReceivedInviteResponse;
import com.chronicles.exception.CodedResponseStatusException;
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
    public static final int MAX_PLAYERS_PER_CAMPAIGN = 10;
    public static final int MAX_PENDING_INVITES_PER_CAMPAIGN = 10;

    private final CampaignRepository campaignRepository;
    private final CampaignPlayerRepository campaignPlayerRepository;
    private final CampaignInviteRepository campaignInviteRepository;
    private final UserRepository userRepository;
    private final AdminAuditLogger adminAuditLogger;
    private final InviteRateLimitService inviteRateLimitService;
    private final NotificationService notificationService;
    private final Clock clock;

    /**
     * Convida um usuário por e-mail. A resposta é sempre a mesma (uniforme) para e-mail cadastrado,
     * inexistente ou já convidado, para não revelar se uma conta existe (FR-INV-01).
     */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public InviteSentResponse invite(UUID campaignId, String rawEmail, User actor) {
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!campaign.getDm().getId().equals(actor.getId()) && actor.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre pode convidar jogadores");
        }

        // D-21: toda tentativa autorizada conta, inclusive e-mail inexistente; a linha sobrevive aos 400/409 abaixo.
        inviteRateLimitService.checkAndRecord(actor.getId());

        // Trava a campanha antes dos limites: convites simultâneos não passam de 10 pendentes e não disputam o
        // índice único do PENDING (WR-04). A trava vale até o fim da transação.
        campaignRepository.findByIdForUpdate(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        Instant now = clock.instant();

        // Limites que não dependem do alvo vêm antes da consulta ao usuário: o erro não revela se o e-mail existe.
        if (campaignPlayerRepository.countByCampaignId(campaignId) >= MAX_PLAYERS_PER_CAMPAIGN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esta campanha já tem 10 jogadores. Remova um jogador para convidar mais.");
        }
        if (campaignInviteRepository.countByCampaignIdAndStatusAndCreatedAtAfter(
                campaignId, CampaignInviteStatus.PENDING, now.minus(INVITE_TTL)) >= MAX_PENDING_INVITES_PER_CAMPAIGN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esta campanha já tem 10 convites pendentes. Cancele um convite ou aguarde a resposta.");
        }

        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        Optional<User> target = userRepository.findByEmail(email);

        // Auditoria de admin em campanha alheia (D-24, D-27): só ids, nunca o e-mail.
        adminAuditLogger.logIfForeignAdmin("INVITE", actor, campaign, target.map(User::getId).orElse(null));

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

        Optional<CampaignInvite> pending = campaignInviteRepository
                .findFirstByCampaignIdAndInviteeIdAndStatus(campaignId, invitee.getId(), CampaignInviteStatus.PENDING);
        if (pending.isPresent() && pending.get().getCreatedAt().plus(INVITE_TTL).isAfter(now)) {
            return InviteSentResponse.uniform();
        }

        // PENDING expirado vira CANCELLED antes do INSERT, para não violar o índice único parcial.
        UUID expiredInviteId = pending.map(CampaignInvite::getId).orElse(null);
        campaignInviteRepository.cancelExpiredPending(campaignId, invitee.getId(), now.minus(INVITE_TTL), now);
        if (expiredInviteId != null) {
            notificationService.deleteInviteReceived(expiredInviteId);
        }

        CampaignInvite saved = campaignInviteRepository.save(CampaignInvite.builder()
                .campaign(campaign)
                .invitee(invitee)
                .invitedBy(actor)
                .status(CampaignInviteStatus.PENDING)
                .createdAt(now)
                .build());

        notificationService.notify(NotificationType.INVITE_RECEIVED, invitee.getId(), actor.getId(), campaignId, saved.getId());

        return InviteSentResponse.uniform();
    }

    @Transactional(readOnly = true)
    public List<PendingInviteResponse> getPendingInvites(UUID campaignId, User actor) {
        loadCampaignForDm(campaignId, actor, "Apenas o Mestre pode ver os convites pendentes");
        Instant cutoff = clock.instant().minus(INVITE_TTL);
        return campaignInviteRepository
                .findAllByCampaignIdAndStatusAndCreatedAtAfterOrderByCreatedAtDesc(
                        campaignId, CampaignInviteStatus.PENDING, cutoff)
                .stream()
                .map(invite -> PendingInviteResponse.builder()
                        .id(invite.getId())
                        .inviteeUserId(invite.getInvitee().getId())
                        .inviteeName(invite.getInvitee().getDisplayName())
                        .inviteeEmail(invite.getInvitee().getEmail())
                        .createdAt(invite.getCreatedAt())
                        .expiresAt(invite.getCreatedAt().plus(INVITE_TTL))
                        .build())
                .toList();
    }

    @Transactional
    public void cancel(UUID campaignId, UUID inviteId, User actor) {
        Campaign campaign = loadCampaignForDm(campaignId, actor, "Apenas o Mestre pode cancelar convites");
        // Mesma trava do aceite: cancelar e aceitar o mesmo convite não correm ao mesmo tempo (WR-04).
        campaignRepository.findByIdForUpdate(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        CampaignInvite invite = campaignInviteRepository.findByIdAndCampaignId(inviteId, campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Convite não encontrado"));

        if (invite.getStatus() != CampaignInviteStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este convite não está mais pendente.");
        }

        invite.setStatus(CampaignInviteStatus.CANCELLED);
        invite.setRespondedAt(clock.instant());
        campaignInviteRepository.save(invite);

        notificationService.deleteInviteReceived(invite.getId());

        adminAuditLogger.logIfForeignAdmin("CANCEL_INVITE", actor, campaign, invite.getInvitee().getId());
    }

    private Campaign loadCampaignForDm(UUID campaignId, User actor, String forbiddenMessage) {
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));
        if (!campaign.getDm().getId().equals(actor.getId()) && actor.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, forbiddenMessage);
        }
        return campaign;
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

        // WR-04: trava a campanha e só então revalida o status. Sem isso, um cancelamento que comitou entre a
        // leitura e o enrollPlayer viraria vínculo. A instância em cache pode estar velha; o status vem do banco.
        campaignRepository.findByIdForUpdate(invite.getCampaign().getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));
        CampaignInviteStatus currentStatus = campaignInviteRepository.findStatusById(inviteId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Convite não encontrado"));
        if (currentStatus != CampaignInviteStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este convite não está mais disponível.");
        }

        Instant now = clock.instant();
        if (!invite.getCreatedAt().plus(INVITE_TTL).isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.GONE,
                    "Este convite expirou. Peça ao Mestre para convidar você de novo.");
        }

        // enrollPlayer já marca o convite como ACCEPTED (acceptPendingFor); não salvar a entidade de novo.
        enrollPlayer(invite.getCampaign(), user);
    }

    @Transactional
    public void decline(UUID inviteId, User user) {
        CampaignInvite invite = campaignInviteRepository.findByIdAndInviteeId(inviteId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Convite não encontrado"));

        // Mesma trava e mesma releitura do accept(): recusar não sobrescreve um ACCEPTED ou CANCELLED que
        // comitou entre a leitura e o save, e o status terminal continua final. A instância em cache pode
        // estar velha; o status vem do banco.
        campaignRepository.findByIdForUpdate(invite.getCampaign().getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));
        CampaignInviteStatus currentStatus = campaignInviteRepository.findStatusById(inviteId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Convite não encontrado"));
        if (currentStatus != CampaignInviteStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este convite não está mais disponível.");
        }

        invite.setStatus(CampaignInviteStatus.DECLINED);
        invite.setRespondedAt(clock.instant());
        campaignInviteRepository.save(invite);

        UUID dmId = invite.getCampaign().getDm().getId();
        notificationService.markInviteReceivedReadByRefId(inviteId);
        notificationService.notify(NotificationType.INVITE_DECLINED, dmId, user.getId(), invite.getCampaign().getId(), inviteId);
    }

    /**
     * Rotina única de inscrição, compartilhada pelo aceite do convite e pelo ingresso por código.
     */
    @Transactional
    public void enrollPlayer(Campaign campaign, User user) {
        UUID campaignId = campaign.getId();
        // Trava a linha da campanha antes de contar: aceites e joins simultâneos não passam de 10 jogadores (D-22).
        Campaign locked = campaignRepository.findByIdForUpdate(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));
        UUID dmId = locked.getDm().getId();

        if (campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, user.getId())) {
            notificationService.markLiveInviteReceivedRead(user.getId(), campaignId);
            campaignInviteRepository.acceptPendingFor(campaignId, user.getId(), clock.instant());
            return;
        }

        if (campaignPlayerRepository.countByCampaignId(campaignId) >= MAX_PLAYERS_PER_CAMPAIGN) {
            throw new CodedResponseStatusException(HttpStatus.CONFLICT, "Campanha cheia.", CodedResponseStatusException.CAMPAIGN_FULL);
        }

        campaignPlayerRepository.save(CampaignPlayer.builder()
                .id(new CampaignPlayerId(campaignId, user.getId()))
                .campaign(locked)
                .user(user)
                .build());

        // Marca apenas convite PENDING vivo como lido antes de convertê-lo para ACCEPTED (D-23).
        notificationService.markLiveInviteReceivedRead(user.getId(), campaignId);
        campaignInviteRepository.acceptPendingFor(campaignId, user.getId(), clock.instant());
        notificationService.notify(NotificationType.PLAYER_JOINED, dmId, user.getId(), campaignId, null);
    }
}
