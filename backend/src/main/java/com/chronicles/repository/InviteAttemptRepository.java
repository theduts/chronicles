package com.chronicles.repository;

import com.chronicles.domain.InviteAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InviteAttemptRepository extends JpaRepository<InviteAttempt, UUID> {

    long countByUserIdAndCreatedAtAfter(UUID userId, Instant cutoff);

    Optional<InviteAttempt> findFirstByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(UUID userId, Instant cutoff);
}
