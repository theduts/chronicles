package com.chronicles.scheduler;

import com.chronicles.domain.AccountDeletionAttempt;
import com.chronicles.repository.AccountDeletionAttemptRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@SpringBootTest
@Transactional
class AccountDeletionAttemptCleanupJobTest {

    @Autowired
    private AccountDeletionAttemptRepository attemptRepository;

    @Autowired
    private AccountDeletionAttemptCleanupJob cleanupJob;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("cleanupStaleAttempts passa cutoff exato de 7 dias antes do relógio injetado")
    void shouldPassExactSevenDaysCutoff() {
        AccountDeletionAttemptRepository repository = mock(AccountDeletionAttemptRepository.class);
        Instant fixedInstant = Instant.parse("2026-12-04T03:05:00Z");
        Clock fixedClock = Clock.fixed(fixedInstant, ZoneOffset.UTC);

        AccountDeletionAttemptCleanupJob job = new AccountDeletionAttemptCleanupJob(repository, fixedClock);
        job.cleanupStaleAttempts();

        ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);
        verify(repository).deleteByLastAttemptAtBefore(captor.capture());
        assertThat(captor.getValue()).isEqualTo(fixedInstant.minus(Duration.ofDays(7)));
    }

    @Test
    @DisplayName("cleanupStaleAttempts remove registros com mais de 7 dias, preserva recentes e é idempotente")
    void shouldDeleteStaleAttemptsAndKeepFreshAttempts() {
        Instant now = Instant.now();
        UUID staleUserId = UUID.randomUUID();
        UUID freshUserId = UUID.randomUUID();

        attemptRepository.save(AccountDeletionAttempt.builder()
                .userId(staleUserId)
                .attemptCount(3)
                .firstAttemptAt(now.minus(Duration.ofDays(9)))
                .lastAttemptAt(now.minus(Duration.ofDays(8)))
                .build());

        attemptRepository.save(AccountDeletionAttempt.builder()
                .userId(freshUserId)
                .attemptCount(2)
                .firstAttemptAt(now.minus(Duration.ofHours(2)))
                .lastAttemptAt(now.minus(Duration.ofHours(1)))
                .build());

        entityManager.flush();
        entityManager.clear();

        cleanupJob.cleanupStaleAttempts();
        entityManager.flush();
        entityManager.clear();

        assertThat(attemptRepository.findById(staleUserId)).isEmpty();
        assertThat(attemptRepository.findById(freshUserId)).isPresent();

        // Idempotente na segunda execução
        cleanupJob.cleanupStaleAttempts();
        entityManager.flush();
        entityManager.clear();

        assertThat(attemptRepository.findById(freshUserId)).isPresent();
    }
}
