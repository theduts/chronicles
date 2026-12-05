package com.chronicles.repository;

import com.chronicles.domain.InviteAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InviteAttemptRepository extends JpaRepository<InviteAttempt, UUID> {

    /**
     * Trava de aconselhamento (advisory lock) por usuário, mantida até o fim da transação corrente. Serializa as
     * tentativas de convite do mesmo Mestre: contagem e gravação deixam de ser um check-then-act (WR-03).
     */
    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(:key))) AS locked", nativeQuery = true)
    int lockUser(@Param("key") String key);

    long countByUserIdAndCreatedAtAfter(UUID userId, Instant cutoff);

    /** Limpeza diária (D-20): a janela de contagem é de 1h, linhas mais velhas não pesam mais. */
    @Modifying
    @Transactional
    long deleteByCreatedAtBefore(Instant cutoff);

    Optional<InviteAttempt> findFirstByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(UUID userId, Instant cutoff);

    @Modifying(flushAutomatically = true)
    long deleteByUserId(UUID userId);
}
