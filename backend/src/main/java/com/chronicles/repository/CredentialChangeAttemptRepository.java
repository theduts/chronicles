package com.chronicles.repository;

import com.chronicles.domain.CredentialChangeAttempt;
import com.chronicles.domain.CredentialChangeAttemptId;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CredentialChangeAttemptRepository
        extends JpaRepository<CredentialChangeAttempt, CredentialChangeAttemptId> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM CredentialChangeAttempt a WHERE a.userId = :userId AND a.kind = :kind")
    Optional<CredentialChangeAttempt> findForUpdate(@Param("userId") UUID userId, @Param("kind") String kind);

    @Modifying
    @Query(value = """
            INSERT INTO credential_change_attempts (user_id, kind, attempt_count, first_attempt_at, last_attempt_at)
            VALUES (:userId, :kind, 0, :now, :now)
            ON CONFLICT (user_id, kind) DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("userId") UUID userId, @Param("kind") String kind, @Param("now") Instant now);

    @Modifying
    long deleteByUserId(UUID userId);

    @Modifying
    long deleteByLastAttemptAtBefore(Instant cutoff);
}
