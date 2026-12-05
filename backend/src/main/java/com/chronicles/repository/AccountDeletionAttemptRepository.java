package com.chronicles.repository;

import com.chronicles.domain.AccountDeletionAttempt;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountDeletionAttemptRepository extends JpaRepository<AccountDeletionAttempt, UUID> {

    @Modifying
    @Query(value = "INSERT INTO account_deletion_attempts (user_id, attempt_count, first_attempt_at, last_attempt_at) "
            + "VALUES (:userId, 0, :now, :now) ON CONFLICT (user_id) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("userId") UUID userId, @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AccountDeletionAttempt a where a.userId = :userId")
    Optional<AccountDeletionAttempt> findByIdForUpdate(@Param("userId") UUID userId);

    @Modifying
    @Transactional
    long deleteByLastAttemptAtBefore(Instant cutoff);
}
