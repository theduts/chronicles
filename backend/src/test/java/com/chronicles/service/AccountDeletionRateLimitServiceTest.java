package com.chronicles.service;

import com.chronicles.domain.AccountDeletionAttempt;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.repository.AccountDeletionAttemptRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountDeletionRateLimitServiceTest {

    @Mock
    private AccountDeletionAttemptRepository attemptRepository;

    @Test
    @DisplayName("Bloqueia progressivamente na 3ª tentativa (1min), faz short-circuit durante bloqueio e libera com releaseAttempt")
    void reserveAttempt_progressiveBlockAndRelease() {
        Instant t0 = Instant.parse("2026-12-04T12:00:00Z");
        Clock fixedClock = Clock.fixed(t0, ZoneOffset.UTC);
        AccountDeletionRateLimitService service = new AccountDeletionRateLimitService(attemptRepository, fixedClock);

        UUID userId = UUID.randomUUID();
        AccountDeletionAttempt row = AccountDeletionAttempt.builder()
                .userId(userId)
                .attemptCount(2)
                .firstAttemptAt(t0.minusSeconds(30))
                .lastAttemptAt(t0.minusSeconds(10))
                .build();

        when(attemptRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(row));
        when(attemptRepository.save(any(AccountDeletionAttempt.class))).thenAnswer(inv -> inv.getArgument(0));

        // 3ª tentativa ativa o Tier 1 (1 minuto)
        int count = service.reserveAttempt(userId);
        assertThat(count).isEqualTo(3);
        assertThat(row.getBlockedUntil()).isEqualTo(t0.plus(Duration.ofMinutes(1)));
        assertThat(service.blockSecondsAfterFailure(count)).hasValue(60L);

        // Durante o bloqueio ativo, faz short-circuit sem incrementar attemptCount (anti-escalação)
        assertThatThrownBy(() -> service.reserveAttempt(userId))
                .isInstanceOf(RateLimitedActionException.class);
        assertThat(row.getAttemptCount()).isEqualTo(3);

        // releaseAttempt devolve a tentativa e limpa o bloqueio
        service.releaseAttempt(userId);
        assertThat(row.getAttemptCount()).isEqualTo(2);
        assertThat(row.getBlockedUntil()).isNull();
    }

    @Test
    @DisplayName("Zera o contador automaticamente após 24h sem tentativas")
    void reserveAttempt_resetsAfter24Hours() {
        Instant t0 = Instant.parse("2026-12-04T12:00:00Z");
        Clock fixedClock = Clock.fixed(t0, ZoneOffset.UTC);
        AccountDeletionRateLimitService service = new AccountDeletionRateLimitService(attemptRepository, fixedClock);

        UUID userId = UUID.randomUUID();
        AccountDeletionAttempt stale = AccountDeletionAttempt.builder()
                .userId(userId)
                .attemptCount(5)
                .blockedUntil(t0.minus(Duration.ofHours(23)))
                .firstAttemptAt(t0.minus(Duration.ofHours(26)))
                .lastAttemptAt(t0.minus(Duration.ofHours(25)))
                .build();

        when(attemptRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(stale));
        when(attemptRepository.save(any(AccountDeletionAttempt.class))).thenAnswer(inv -> inv.getArgument(0));

        int count = service.reserveAttempt(userId);
        assertThat(count).isEqualTo(1);
        assertThat(stale.getBlockedUntil()).isNull();
    }

    @Test
    @DisplayName("Escala bloqueio para Tier 2 (5min na 5ª falha) e Tier 3 (30min na 10ª falha)")
    void reserveAttempt_escalatesToTier2AndTier3() {
        Instant t0 = Instant.parse("2026-12-04T12:00:00Z");
        Clock fixedClock = Clock.fixed(t0, ZoneOffset.UTC);
        AccountDeletionRateLimitService service = new AccountDeletionRateLimitService(attemptRepository, fixedClock);

        UUID userId = UUID.randomUUID();
        AccountDeletionAttempt row = AccountDeletionAttempt.builder()
                .userId(userId)
                .attemptCount(4)
                .blockedUntil(t0.minusSeconds(1))
                .firstAttemptAt(t0.minus(Duration.ofMinutes(10)))
                .lastAttemptAt(t0.minus(Duration.ofMinutes(2)))
                .build();

        when(attemptRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(row));
        when(attemptRepository.save(any(AccountDeletionAttempt.class))).thenAnswer(inv -> inv.getArgument(0));

        // 5ª tentativa -> Tier 2 (5 minutos = 300s)
        int tier2Count = service.reserveAttempt(userId);
        assertThat(tier2Count).isEqualTo(5);
        assertThat(row.getBlockedUntil()).isEqualTo(t0.plus(Duration.ofMinutes(5)));
        assertThat(service.blockSecondsAfterFailure(tier2Count)).hasValue(300L);

        // Simula avanço até 9 falhas com bloqueio anterior já expirado -> 10ª tentativa ativa Tier 3 (30min = 1800s)
        row.setAttemptCount(9);
        row.setBlockedUntil(t0.minusSeconds(1));

        int tier3Count = service.reserveAttempt(userId);
        assertThat(tier3Count).isEqualTo(10);
        assertThat(row.getBlockedUntil()).isEqualTo(t0.plus(Duration.ofMinutes(30)));
        assertThat(service.blockSecondsAfterFailure(tier3Count)).hasValue(1800L);
    }
}
