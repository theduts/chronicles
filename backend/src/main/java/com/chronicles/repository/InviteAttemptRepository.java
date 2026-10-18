package com.chronicles.repository;

import com.chronicles.domain.InviteAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InviteAttemptRepository extends JpaRepository<InviteAttempt, UUID> {

    long countByUserIdAndCreatedAtAfter(UUID userId, Instant cutoff);

    /** Limpeza diária (D-20): a janela de contagem é de 1h, linhas mais velhas não pesam mais. */
    @Modifying
    @Transactional
    long deleteByCreatedAtBefore(Instant cutoff);

    Optional<InviteAttempt> findFirstByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(UUID userId, Instant cutoff);
}
