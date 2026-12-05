package com.chronicles.repository;

import com.chronicles.domain.Notification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    String VISIBLE_PREDICATE = "n.recipientUserId = :uid and (n.read = true or n.type not in (com.chronicles.domain.NotificationType.INVITE_RECEIVED, com.chronicles.domain.NotificationType.REVIEW_REQUESTED) or (n.type = com.chronicles.domain.NotificationType.INVITE_RECEIVED and exists (select 1 from CampaignInvite i where i.id = n.refId and i.status = com.chronicles.domain.CampaignInviteStatus.PENDING and i.createdAt > :inviteCutoff)) or (n.type = com.chronicles.domain.NotificationType.REVIEW_REQUESTED and exists (select 1 from CharacterReviewTicket t where t.id = n.refId and t.status = com.chronicles.domain.ReviewTicketStatus.PENDING)))";

    @Query("select count(n) from Notification n where n.read = false and " + VISIBLE_PREDICATE)
    long countVisibleUnread(@Param("uid") UUID uid, @Param("inviteCutoff") Instant inviteCutoff);

    @Query("select count(n) from Notification n where n.recipientUserId = :uid and n.read = false and n.type not in (com.chronicles.domain.NotificationType.INVITE_RECEIVED, com.chronicles.domain.NotificationType.REVIEW_REQUESTED)")
    long countUnreadInformational(@Param("uid") UUID uid);

    @Query("select n from Notification n where n.read = false and " + VISIBLE_PREDICATE + " order by n.createdAt desc, n.id desc")
    List<Notification> findVisibleUnread(@Param("uid") UUID uid, @Param("inviteCutoff") Instant inviteCutoff, Pageable pageable);

    @Query("select n from Notification n where n.read = false and " + VISIBLE_PREDICATE + " and (n.createdAt < :createdAt or (n.createdAt = :createdAt and n.id < :id)) order by n.createdAt desc, n.id desc")
    List<Notification> findVisibleUnreadAfter(@Param("uid") UUID uid, @Param("inviteCutoff") Instant inviteCutoff, @Param("createdAt") Instant createdAt, @Param("id") UUID id, Pageable pageable);

    @Query("select n from Notification n where n.recipientUserId = :uid and n.read = true order by n.createdAt desc, n.id desc")
    List<Notification> findRead(@Param("uid") UUID uid, Pageable pageable);

    @Query("select n from Notification n where n.recipientUserId = :uid and n.read = true and (n.createdAt < :createdAt or (n.createdAt = :createdAt and n.id < :id)) order by n.createdAt desc, n.id desc")
    List<Notification> findReadAfter(@Param("uid") UUID uid, @Param("createdAt") Instant createdAt, @Param("id") UUID id, Pageable pageable);

    Optional<Notification> findByIdAndRecipientUserId(UUID id, UUID recipientUserId);

    @Modifying(flushAutomatically = true)
    @Query("update Notification n set n.read = true, n.readAt = :now " +
           "where n.recipientUserId = :uid " +
           "and n.type = com.chronicles.domain.NotificationType.INVITE_RECEIVED " +
           "and n.campaignId = :campaignId and n.read = false " +
           "and exists (select 1 from CampaignInvite i where i.id = n.refId " +
           "and i.status = com.chronicles.domain.CampaignInviteStatus.PENDING " +
           "and i.createdAt > :inviteCutoff)")
    int markLiveInviteReceivedRead(@Param("uid") UUID uid, @Param("campaignId") UUID campaignId,
                                   @Param("inviteCutoff") Instant inviteCutoff, @Param("now") Instant now);

    @Modifying(flushAutomatically = true)
    @Query("update Notification n set n.read = true, n.readAt = :now " +
           "where n.type = com.chronicles.domain.NotificationType.INVITE_RECEIVED " +
           "and n.refId = :inviteId and n.read = false")
    int markInviteReceivedReadByRefId(@Param("inviteId") UUID inviteId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true)
    @Query("update Notification n set n.read = true, n.readAt = :now where n.type = com.chronicles.domain.NotificationType.REVIEW_REQUESTED and n.refId = :ticketId and n.read = false")
    int markReviewRequestedRead(@Param("ticketId") UUID ticketId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true)
    @Query("delete from Notification n where n.type = com.chronicles.domain.NotificationType.INVITE_RECEIVED and n.refId = :inviteId")
    int deleteInviteReceivedByRefId(@Param("inviteId") UUID inviteId);

    @Modifying(flushAutomatically = true)
    @Query("update Notification n set n.read = true, n.readAt = :now where n.recipientUserId = :uid and n.read = false and n.type not in (com.chronicles.domain.NotificationType.INVITE_RECEIVED, com.chronicles.domain.NotificationType.REVIEW_REQUESTED)")
    int markAllInformationalRead(@Param("uid") UUID uid, @Param("now") Instant now);

    @Query("select c.id as id, c.name as name from Character c where c.id in :ids")
    List<CharacterNameProjection> findCharacterNames(@Param("ids") Collection<UUID> ids);

    @Query("select t.id as id, t.character.name as characterName from CharacterReviewTicket t where t.id in :ids")
    List<TicketCharacterNameProjection> findTicketCharacterNames(@Param("ids") Collection<UUID> ids);

    @Modifying(flushAutomatically = true)
    @Query("delete from Notification n where n.read = true and n.readAt < :cutoff")
    int deleteReadBefore(@Param("cutoff") Instant cutoff);

    @Modifying(flushAutomatically = true)
    @Query("delete from Notification n where n.read = false and n.createdAt < :cutoff")
    int deleteUnreadCreatedBefore(@Param("cutoff") Instant cutoff);

    @Modifying(flushAutomatically = true)
    @Query("delete from Notification n where n.type = com.chronicles.domain.NotificationType.REVIEW_REQUESTED and n.refId in :ticketIds")
    int deleteReviewRequestedByRefIds(@Param("ticketIds") Collection<UUID> ticketIds);

    @Modifying(flushAutomatically = true)
    @Query("delete from Notification n where n.type in (com.chronicles.domain.NotificationType.INVITE_RECEIVED, com.chronicles.domain.NotificationType.INVITE_DECLINED) and n.refId in :inviteIds")
    int deleteInviteNotificationsByRefIds(@Param("inviteIds") Collection<UUID> inviteIds);

    interface CharacterNameProjection {
        UUID getId();
        String getName();
    }

    interface TicketCharacterNameProjection {
        UUID getId();
        String getCharacterName();
    }
}
