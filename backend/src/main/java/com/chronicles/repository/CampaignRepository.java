package com.chronicles.repository;

import com.chronicles.domain.Campaign;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CampaignRepository extends JpaRepository<Campaign, UUID> {
    List<Campaign> findAllByDmId(UUID dmId);
    long countByDmId(UUID dmId);
    Optional<Campaign> findByInviteCode(String inviteCode);
    boolean existsByIdAndDmId(UUID id, UUID dmId);

    /** SELECT ... FOR UPDATE: serializa inscrições concorrentes na mesma campanha (limite de 10 jogadores). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Campaign c where c.id = :id")
    Optional<Campaign> findByIdForUpdate(@Param("id") UUID id);

    @Query("SELECT DISTINCT c FROM Campaign c LEFT JOIN c.players p WHERE c.dm.id = :userId OR p.user.id = :userId")
    List<Campaign> findAllForUser(@Param("userId") UUID userId);

    @Query("SELECT DISTINCT c FROM Campaign c JOIN c.players p WHERE p.user.id = :userId")
    List<Campaign> findAllByPlayerUserId(@Param("userId") UUID userId);
}
