package com.chronicles.repository;

import com.chronicles.domain.Notification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    String VISIBLE_PREDICATE = "n.recipientUserId = :uid and (n.read = true or n.type not in (com.chronicles.domain.NotificationType.INVITE_RECEIVED, com.chronicles.domain.NotificationType.REVIEW_REQUESTED) or (n.type = com.chronicles.domain.NotificationType.INVITE_RECEIVED and exists (select 1 from CampaignInvite i where i.id = n.refId and i.status = com.chronicles.domain.CampaignInviteStatus.PENDING and i.createdAt > :inviteCutoff)) or (n.type = com.chronicles.domain.NotificationType.REVIEW_REQUESTED and exists (select 1 from CharacterReviewTicket t where t.id = n.refId and t.status = com.chronicles.domain.ReviewTicketStatus.PENDING)))";

    @Query("select n from Notification n where " + VISIBLE_PREDICATE + " order by n.read asc, n.createdAt desc, n.id desc")
    List<Notification> findVisibleFirstPage(@Param("uid") UUID uid, @Param("inviteCutoff") Instant inviteCutoff, Pageable pageable);

    @Query("select count(n) from Notification n where n.read = false and " + VISIBLE_PREDICATE)
    long countVisibleUnread(@Param("uid") UUID uid, @Param("inviteCutoff") Instant inviteCutoff);

    @Query("select count(n) from Notification n where n.recipientUserId = :uid and n.read = false and n.type not in (com.chronicles.domain.NotificationType.INVITE_RECEIVED, com.chronicles.domain.NotificationType.REVIEW_REQUESTED)")
    long countUnreadInformational(@Param("uid") UUID uid);

    @Modifying(flushAutomatically = true)
    @Query("update Notification n set n.read = true, n.readAt = :now where n.recipientUserId = :uid and n.type = com.chronicles.domain.NotificationType.INVITE_RECEIVED and n.campaignId = :campaignId and n.read = false")
    int markInviteReceivedRead(@Param("uid") UUID uid, @Param("campaignId") UUID campaignId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true)
    @Query("update Notification n set n.read = true, n.readAt = :now where n.type = com.chronicles.domain.NotificationType.REVIEW_REQUESTED and n.refId = :ticketId and n.read = false")
    int markReviewRequestedRead(@Param("ticketId") UUID ticketId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true)
    @Query("delete from Notification n where n.type = com.chronicles.domain.NotificationType.INVITE_RECEIVED and n.refId = :inviteId")
    int deleteInviteReceivedByRefId(@Param("inviteId") UUID inviteId);
}
