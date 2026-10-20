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

    /**
     * Resolve a campanha pelo código já com SELECT ... FOR UPDATE. Se uma remoção de jogador está trocando o código
     * na mesma linha, o Postgres espera o commit e reavalia o filtro: o código antigo deixa de achar a campanha (WR-04).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Campaign c where c.inviteCode = :inviteCode")
    Optional<Campaign> findByInviteCodeForUpdate(@Param("inviteCode") String inviteCode);

    @Query("SELECT DISTINCT c FROM Campaign c LEFT JOIN c.players p WHERE c.dm.id = :userId OR p.user.id = :userId")
    List<Campaign> findAllForUser(@Param("userId") UUID userId);

    @Query("SELECT DISTINCT c FROM Campaign c JOIN c.players p WHERE p.user.id = :userId")
    List<Campaign> findAllByPlayerUserId(@Param("userId") UUID userId);
}
