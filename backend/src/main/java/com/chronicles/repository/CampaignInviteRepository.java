package com.chronicles.repository;

import com.chronicles.domain.CampaignInvite;
import com.chronicles.domain.CampaignInviteStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CampaignInviteRepository extends JpaRepository<CampaignInvite, UUID> {

    Optional<CampaignInvite> findByIdAndInviteeId(UUID id, UUID inviteeId);

    /** Status lido direto do banco (projeção escalar), ignorando a instância em cache do contexto de persistência. */
    @Query("select i.status from CampaignInvite i where i.id = :id")
    Optional<CampaignInviteStatus> findStatusById(@Param("id") UUID id);

    Optional<CampaignInvite> findByIdAndCampaignId(UUID id, UUID campaignId);

    List<CampaignInvite> findAllByInviteeIdAndStatusAndCreatedAtAfterOrderByCreatedAtDesc(
            UUID inviteeId, CampaignInviteStatus status, Instant cutoff);

    List<CampaignInvite> findAllByCampaignIdAndStatusAndCreatedAtAfterOrderByCreatedAtDesc(
            UUID campaignId, CampaignInviteStatus status, Instant cutoff);

    /** Limpeza diária (FR-INV-05): apaga convites expirados que não viraram vínculo (ACCEPTED fica). */
    @Modifying
    @Transactional
    long deleteByStatusNotAndCreatedAtBefore(CampaignInviteStatus status, Instant cutoff);

    long countByCampaignIdAndStatusAndCreatedAtAfter(UUID campaignId, CampaignInviteStatus status, Instant cutoff);

    Optional<CampaignInvite> findFirstByCampaignIdAndInviteeIdAndStatus(
            UUID campaignId, UUID inviteeId, CampaignInviteStatus status);

    @Query("SELECT i.id FROM CampaignInvite i WHERE i.invitee.id = :userId OR i.invitedBy.id = :userId")
    List<UUID> findIdsByInviteeOrInvitedBy(@Param("userId") UUID userId);

    /**
     * Cancela o PENDING já expirado do par (campanha, convidado). O update em lote faz flush antes,
     * evitando que o Hibernate rode o INSERT do novo PENDING antes do UPDATE contra o índice único parcial.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update CampaignInvite i set i.status = com.chronicles.domain.CampaignInviteStatus.CANCELLED, "
            + "i.respondedAt = :now "
            + "where i.campaign.id = :campaignId and i.invitee.id = :userId "
            + "and i.status = com.chronicles.domain.CampaignInviteStatus.PENDING "
            + "and i.createdAt <= :cutoff")
    int cancelExpiredPending(@Param("campaignId") UUID campaignId,
                             @Param("userId") UUID userId,
                             @Param("cutoff") Instant cutoff,
                             @Param("now") Instant now);

    /** Fecha qualquer PENDING do par (campanha, usuário) como ACCEPTED (aceite ou ingresso por código). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update CampaignInvite i set i.status = com.chronicles.domain.CampaignInviteStatus.ACCEPTED, "
            + "i.respondedAt = :now "
            + "where i.campaign.id = :campaignId and i.invitee.id = :userId "
            + "and i.status = com.chronicles.domain.CampaignInviteStatus.PENDING")
    int acceptPendingFor(@Param("campaignId") UUID campaignId,
                         @Param("userId") UUID userId,
                         @Param("now") Instant now);
}
