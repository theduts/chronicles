package com.chronicles.repository;

import com.chronicles.domain.MediaUploadAttempt;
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
public interface MediaUploadAttemptRepository extends JpaRepository<MediaUploadAttempt, UUID> {

    /**
     * Trava de aconselhamento (advisory lock) por usuário, mantida até o fim da transação corrente.
     * Serializa tentativas de upload/importação do mesmo usuário evitando condições de corrida (D-08, D-10).
     */
    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(:key))) AS locked", nativeQuery = true)
    int lockUser(@Param("key") String key);

    long countByUserIdAndCreatedAtAfter(UUID userId, Instant cutoff);

    /** Limpeza diária de tentativas com mais de 24h/1h. */
    @Modifying
    @Transactional
    long deleteByCreatedAtBefore(Instant cutoff);

    Optional<MediaUploadAttempt> findFirstByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(UUID userId, Instant cutoff);

    @Modifying(flushAutomatically = true)
    long deleteByUserId(UUID userId);
}
