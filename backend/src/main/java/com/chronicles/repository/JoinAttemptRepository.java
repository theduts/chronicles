package com.chronicles.repository;

import com.chronicles.domain.JoinAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Repository
public interface JoinAttemptRepository extends JpaRepository<JoinAttempt, UUID> {

    @Modifying
    @Transactional
    long deleteByLastAttemptAtBefore(Instant cutoff);
}
