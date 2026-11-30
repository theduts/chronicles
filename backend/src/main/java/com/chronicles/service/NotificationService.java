package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Notification;
import com.chronicles.domain.NotificationType;
import com.chronicles.domain.User;
import com.chronicles.dto.notification.NotificationPageResponse;
import com.chronicles.dto.notification.NotificationResponse;
import com.chronicles.dto.notification.UnreadCountResponse;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.NotificationRepository;
import com.chronicles.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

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
    public void markInviteReceivedRead(UUID recipientId, UUID campaignId) {
        notificationRepository.markInviteReceivedRead(recipientId, campaignId, clock.instant().truncatedTo(ChronoUnit.MICROS));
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
        Instant cutoff = clock.instant().minus(INVITE_TTL);
        List<Notification> page = notificationRepository.findVisibleFirstPage(
                user.getId(), cutoff, PageRequest.of(0, DEFAULT_PAGE_SIZE));

        Set<UUID> campaignIds = page.stream()
                .map(Notification::getCampaignId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Set<UUID> actorIds = page.stream()
                .map(Notification::getActorUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<UUID, Campaign> campaigns = campaignRepository.findAllById(campaignIds).stream()
                .collect(Collectors.toMap(Campaign::getId, c -> c));

        Map<UUID, User> actors = userRepository.findAllById(actorIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        List<NotificationResponse> items = page.stream().map(n -> {
            Campaign c = n.getCampaignId() != null ? campaigns.get(n.getCampaignId()) : null;
            String campaignName = c != null ? c.getName() : null;

            String actorName = null;
            if (n.getType() == NotificationType.INVITE_RECEIVED) {
                actorName = (c != null && c.getDm() != null) ? c.getDm().getDisplayName() : null;
            } else if (n.getActorUserId() != null) {
                User actor = actors.get(n.getActorUserId());
                actorName = actor != null ? actor.getDisplayName() : null;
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
                    .actorIsAdmin(false)
                    .characterName(null)
                    .refId(n.getRefId())
                    .build();
        }).toList();

        return NotificationPageResponse.builder()
                .items(items)
                .nextCursor(null)
                .build();
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount(User user) {
        Instant cutoff = clock.instant().minus(INVITE_TTL);
        long unreadCount = notificationRepository.countVisibleUnread(user.getId(), cutoff);
        long unreadInfoCount = notificationRepository.countUnreadInformational(user.getId());
        return new UnreadCountResponse(unreadCount, unreadInfoCount);
    }
}
