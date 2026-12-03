package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Notification;
import com.chronicles.domain.NotificationType;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.notification.NotificationPageResponse;
import com.chronicles.dto.notification.NotificationResponse;
import com.chronicles.dto.notification.UnreadCountResponse;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.NotificationRepository;
import com.chronicles.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NotificationService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 50;
    private static final Duration INVITE_TTL = Duration.ofHours(24);

    private final NotificationRepository notificationRepository;
    private final CampaignRepository campaignRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void notify(NotificationType type, UUID recipientId, UUID actorId, UUID campaignId, UUID refId) {
        if (recipientId == null || recipientId.equals(actorId)) {
            return;
        }

        Notification notification = Notification.builder()
                .recipientUserId(recipientId)
                .actorUserId(actorId)
                .campaignId(campaignId)
                .refId(refId)
                .type(type)
                .read(false)
                .createdAt(clock.instant().truncatedTo(ChronoUnit.MICROS))
                .build();

        notificationRepository.save(notification);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void markLiveInviteReceivedRead(UUID recipientId, UUID campaignId) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(INVITE_TTL);
        notificationRepository.markLiveInviteReceivedRead(recipientId, campaignId, cutoff, now.truncatedTo(ChronoUnit.MICROS));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void markInviteReceivedReadByRefId(UUID inviteId) {
        notificationRepository.markInviteReceivedReadByRefId(inviteId, clock.instant().truncatedTo(ChronoUnit.MICROS));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void markReviewRequestRead(UUID ticketId) {
        notificationRepository.markReviewRequestedRead(ticketId, clock.instant().truncatedTo(ChronoUnit.MICROS));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteInviteReceived(UUID inviteId) {
        notificationRepository.deleteInviteReceivedByRefId(inviteId);
    }

    @Transactional(readOnly = true)
    public NotificationPageResponse list(User user) {
        return list(user, null, null);
    }

    @Transactional(readOnly = true)
    public NotificationPageResponse list(User user, String cursor, Integer size) {
        int pageSize = (size == null) ? DEFAULT_PAGE_SIZE : Math.clamp(size, 1, MAX_PAGE_SIZE);
        Instant cutoff = clock.instant().minus(INVITE_TTL);

        NotificationCursor c = (cursor != null && !cursor.isBlank()) ? NotificationCursor.decode(cursor) : null;

        List<Notification> combined = new ArrayList<>();
        int targetCount = pageSize + 1;

        if (c == null) {
            List<Notification> unread = notificationRepository.findVisibleUnread(
                    user.getId(), cutoff, PageRequest.of(0, targetCount));
            combined.addAll(unread);
            if (combined.size() < targetCount) {
                int remainder = targetCount - combined.size();
                List<Notification> read = notificationRepository.findRead(
                        user.getId(), PageRequest.of(0, remainder));
                combined.addAll(read);
            }
        } else if (!c.read()) {
            List<Notification> unread = notificationRepository.findVisibleUnreadAfter(
                    user.getId(), cutoff, c.createdAt(), c.id(), PageRequest.of(0, targetCount));
            combined.addAll(unread);
            if (combined.size() < targetCount) {
                int remainder = targetCount - combined.size();
                List<Notification> read = notificationRepository.findRead(
                        user.getId(), PageRequest.of(0, remainder));
                combined.addAll(read);
            }
        } else {
            List<Notification> read = notificationRepository.findReadAfter(
                    user.getId(), c.createdAt(), c.id(), PageRequest.of(0, targetCount));
            combined.addAll(read);
        }

        boolean hasNext = combined.size() > pageSize;
        List<Notification> page = hasNext ? combined.subList(0, pageSize) : combined;
        String nextCursor = (hasNext && !page.isEmpty()) ? NotificationCursor.from(page.get(page.size() - 1)).encode() : null;

        Set<UUID> campaignIds = page.stream()
                .map(Notification::getCampaignId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Set<UUID> actorIds = page.stream()
                .map(Notification::getActorUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Set<UUID> ticketIds = page.stream()
                .filter(n -> n.getType() == NotificationType.REVIEW_REQUESTED && n.getRefId() != null)
                .map(Notification::getRefId)
                .collect(Collectors.toSet());

        Set<UUID> charIds = page.stream()
                .filter(n -> (n.getType() == NotificationType.REVIEW_APPROVED
                        || n.getType() == NotificationType.REVIEW_REJECTED
                        || n.getType() == NotificationType.PORTRAIT_REMOVED)
                        && n.getRefId() != null)
                .map(Notification::getRefId)
                .collect(Collectors.toSet());

        Map<UUID, Campaign> campaigns = campaignRepository.findAllById(campaignIds).stream()
                .collect(Collectors.toMap(Campaign::getId, camp -> camp));

        Map<UUID, User> actors = userRepository.findAllById(actorIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        Map<UUID, String> ticketCharacterNames = ticketIds.isEmpty() ? Collections.emptyMap()
                : notificationRepository.findTicketCharacterNames(ticketIds).stream()
                .collect(Collectors.toMap(NotificationRepository.TicketCharacterNameProjection::getId,
                        NotificationRepository.TicketCharacterNameProjection::getCharacterName));

        Map<UUID, String> characterNames = charIds.isEmpty() ? Collections.emptyMap()
                : notificationRepository.findCharacterNames(charIds).stream()
                .collect(Collectors.toMap(NotificationRepository.CharacterNameProjection::getId,
                        NotificationRepository.CharacterNameProjection::getName));

        List<NotificationResponse> items = page.stream().map(n -> {
            Campaign camp = n.getCampaignId() != null ? campaigns.get(n.getCampaignId()) : null;
            String campaignName = camp != null ? camp.getName() : null;

            User actor = n.getActorUserId() != null ? actors.get(n.getActorUserId()) : null;

            boolean isAuthorityAction = n.getType() == NotificationType.PLAYER_REMOVED
                    || n.getType() == NotificationType.PORTRAIT_REMOVED
                    || n.getType() == NotificationType.REVIEW_APPROVED
                    || n.getType() == NotificationType.REVIEW_REJECTED;

            boolean actorHasRoleAdmin = actor != null && actor.getRole() == Role.ROLE_ADMIN;
            boolean isForeignAdmin = actorHasRoleAdmin && (camp == null || camp.getDm() == null || !camp.getDm().getId().equals(actor.getId()));
            boolean actorIsAdmin = isAuthorityAction && isForeignAdmin;

            String actorName = null;
            if (actorIsAdmin) {
                actorName = null;
            } else if (n.getType() == NotificationType.INVITE_RECEIVED) {
                actorName = (camp != null && camp.getDm() != null) ? camp.getDm().getDisplayName() : null;
            } else if (actor != null) {
                actorName = actor.getDisplayName();
            }

            String characterName = null;
            if (n.getType() == NotificationType.REVIEW_REQUESTED) {
                characterName = ticketCharacterNames.get(n.getRefId());
            } else if (n.getType() == NotificationType.REVIEW_APPROVED
                    || n.getType() == NotificationType.REVIEW_REJECTED
                    || n.getType() == NotificationType.PORTRAIT_REMOVED) {
                characterName = characterNames.get(n.getRefId());
            }

            return NotificationResponse.builder()
                    .id(n.getId())
                    .type(n.getType())
                    .read(n.isRead())
                    .actionable(n.getType().isActionable())
                    .createdAt(n.getCreatedAt())
                    .campaignId(n.getCampaignId())
                    .campaignName(campaignName)
                    .actorName(actorName)
                    .actorIsAdmin(actorIsAdmin)
                    .characterName(characterName)
                    .refId(n.getRefId())
                    .build();
        }).toList();

        return NotificationPageResponse.builder()
                .items(items)
                .nextCursor(nextCursor)
                .build();
    }

    @Transactional
    public void markInformationalRead(UUID id, User user) {
        Notification notification = notificationRepository.findByIdAndRecipientUserId(id, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Notificação não encontrada."));

        if (notification.getType().isActionable()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este aviso é resolvido pela própria ação (aceitar, recusar ou revisar).");
        }

        if (notification.isRead()) {
            return;
        }

        notification.setRead(true);
        notification.setReadAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        notificationRepository.save(notification);
    }

    @Transactional
    public void markAllInformationalRead(User user) {
        notificationRepository.markAllInformationalRead(user.getId(), clock.instant().truncatedTo(ChronoUnit.MICROS));
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount(User user) {
        Instant cutoff = clock.instant().minus(INVITE_TTL);
        long unreadCount = notificationRepository.countVisibleUnread(user.getId(), cutoff);
        long unreadInfoCount = notificationRepository.countUnreadInformational(user.getId());
        return new UnreadCountResponse(unreadCount, unreadInfoCount);
    }
}
