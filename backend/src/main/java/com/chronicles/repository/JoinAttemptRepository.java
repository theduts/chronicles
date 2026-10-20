package com.chronicles.repository;

import com.chronicles.domain.JoinAttempt;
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
public interface JoinAttemptRepository extends JpaRepository<JoinAttempt, UUID> {

    /**
     * Cria a linha do usuário com contador zero se ainda não existir. O ON CONFLICT evita que duas
     * primeiras falhas simultâneas colidam na chave primária (WR-02).
     */
    @Modifying
    @Query(value = "INSERT INTO join_attempts (user_id, attempt_count, first_attempt_at, last_attempt_at) "
            + "VALUES (:userId, 0, :now, :now) ON CONFLICT (user_id) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("userId") UUID userId, @Param("now") Instant now);

    /** Lê a linha com SELECT ... FOR UPDATE, serializando as falhas simultâneas do mesmo usuário (WR-02). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from JoinAttempt j where j.userId = :userId")
    Optional<JoinAttempt> findByIdForUpdate(@Param("userId") UUID userId);

    @Modifying
    @Transactional
    long deleteByLastAttemptAtBefore(Instant cutoff);
}
