package com.chronicles.service;

import com.chronicles.domain.JoinAttempt;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.repository.JoinAttemptRepository;
import com.chronicles.support.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JoinRateLimitServiceTest {

    private JoinAttemptRepository repository;
    private MutableClock clock;
    private JoinRateLimitService service;
    private Map<UUID, JoinAttempt> storage;

    @BeforeEach
    void setUp() {
        repository = mock(JoinAttemptRepository.class);
        clock = new MutableClock(Instant.parse("2026-10-01T12:00:00Z"), ZoneOffset.UTC);
        service = new JoinRateLimitService(repository, clock);
        storage = new HashMap<>();
        wireRepository();
    }

    private void wireRepository() {
        when(repository.findById(any(UUID.class))).thenAnswer(inv -> Optional.ofNullable(storage.get(inv.<UUID>getArgument(0))));
        when(repository.findByIdForUpdate(any(UUID.class))).thenAnswer(inv -> Optional.ofNullable(storage.get(inv.<UUID>getArgument(0))));
        when(repository.insertIfAbsent(any(UUID.class), any(Instant.class))).thenAnswer(inv -> {
            UUID userId = inv.getArgument(0);
            Instant now = inv.getArgument(1);
            if (storage.containsKey(userId)) {
                return 0;
            }
            storage.put(userId, JoinAttempt.builder()
                    .userId(userId)
                    .attemptCount(0)
                    .firstAttemptAt(now)
                    .lastAttemptAt(now)
                    .build());
            return 1;
        });
        when(repository.save(any(JoinAttempt.class))).thenAnswer(inv -> {
            JoinAttempt attempt = inv.getArgument(0);
            storage.put(attempt.getUserId(), attempt);
            return attempt;
        });
        doAnswer(inv -> {
            JoinAttempt attempt = inv.getArgument(0);
            storage.remove(attempt.getUserId());
            return null;
        }).when(repository).delete(any(JoinAttempt.class));
    }

    /** Uma tentativa com código inválido: reserva antes da avaliação e calcula a resposta da falha (404). */
    private OptionalLong failure(UUID user) {
        return service.blockSecondsAfterFailure(service.reserveAttempt(user));
    }

    @Test
    @DisplayName("failures 1 and 2 do not block; the 3rd returns 60 seconds")
    void shouldBlockOnThirdFailureForOneMinute() {
        UUID user = UUID.randomUUID();

        assertThat(failure(user)).isEmpty();
        assertThat(failure(user)).isEmpty();
        assertThat(storage.get(user).getBlockedUntil()).isNull();

        OptionalLong third = failure(user);

        assertThat(third).hasValue(60L);
        assertThat(storage.get(user).getAttemptCount()).isEqualTo(3);
        assertThat(storage.get(user).getBlockedUntil()).isEqualTo(clock.instant().plus(Duration.ofMinutes(1)));
    }

    @Test
    @DisplayName("failure 5 returns 300 seconds and failure 10 returns 1800 seconds")
    void shouldEscalateToFiveAndThirtyMinutes() {
        UUID user = UUID.randomUUID();
        OptionalLong result = OptionalLong.empty();

        for (int i = 1; i <= 10; i++) {
            clock.advance(Duration.ofMinutes(31));
            result = failure(user);
            if (i == 5) {
                assertThat(result).hasValue(300L);
            }
            if (i == 4) {
                assertThat(result).hasValue(60L);
            }
        }

        assertThat(result).hasValue(1800L);
        assertThat(storage.get(user).getAttemptCount()).isEqualTo(10);
    }

    @Test
    @DisplayName("reserveAttempt throws with the remaining seconds during a block and passes after it")
    void shouldThrowDuringBlockAndPassAfter() {
        UUID user = UUID.randomUUID();
        failure(user);
        failure(user);
        failure(user);

        clock.advance(Duration.ofSeconds(30));

        assertThatThrownBy(() -> service.reserveAttempt(user))
                .isInstanceOf(RateLimitedActionException.class)
                .satisfies(ex -> {
                    RateLimitedActionException rate = (RateLimitedActionException) ex;
                    assertThat(rate.getRetryAfterSeconds()).isBetween(29L, 30L);
                    assertThat(rate.getDetail()).isEqualTo(JoinRateLimitService.BLOCK_DETAIL);
                });

        clock.advance(Duration.ofSeconds(31));
        assertThat(service.reserveAttempt(user)).isEqualTo(4);
    }

    @Test
    @DisplayName("a reserve during the block never writes, so it does not escalate the block")
    void shouldNotWriteWhenCheckingBlockedUser() {
        UUID user = UUID.randomUUID();
        failure(user);
        failure(user);
        failure(user);
        reset(repository);
        wireRepository();

        assertThatThrownBy(() -> service.reserveAttempt(user)).isInstanceOf(RateLimitedActionException.class);

        verify(repository, never()).save(any());
        assertThat(storage.get(user).getAttemptCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("reserveAttempt passes for a user without a row and counts the attempt")
    void shouldPassForUnknownUser() {
        UUID user = UUID.randomUUID();

        assertThat(service.reserveAttempt(user)).isEqualTo(1);
        assertThat(storage.get(user).getAttemptCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("WR-01: attempts reserved before any result is known already trigger the block, so a burst is capped at 3")
    void shouldCapParallelBurstAtFirstTier() {
        UUID user = UUID.randomUUID();

        // três requisições paralelas passam pela reserva sem nenhuma resposta ainda
        assertThat(service.reserveAttempt(user)).isEqualTo(1);
        assertThat(service.reserveAttempt(user)).isEqualTo(2);
        assertThat(service.reserveAttempt(user)).isEqualTo(3);

        // a 4ª e as seguintes da mesma rajada são barradas antes de avaliar o código
        assertThatThrownBy(() -> service.reserveAttempt(user)).isInstanceOf(RateLimitedActionException.class);
        assertThatThrownBy(() -> service.reserveAttempt(user)).isInstanceOf(RateLimitedActionException.class);
        assertThat(storage.get(user).getAttemptCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("blockSecondsAfterFailure reports the block only for the attempt that reached a tier")
    void shouldReportBlockOnlyForTierAttempts() {
        assertThat(service.blockSecondsAfterFailure(2)).isEmpty();
        assertThat(service.blockSecondsAfterFailure(3)).hasValue(60L);
        assertThat(service.blockSecondsAfterFailure(5)).hasValue(300L);
        assertThat(service.blockSecondsAfterFailure(10)).hasValue(1800L);
    }

    @Test
    @DisplayName("releaseAttempt gives back a reservation and clears the provisional block")
    void shouldReleaseReservationAndClearProvisionalBlock() {
        UUID user = UUID.randomUUID();
        failure(user);
        failure(user);
        service.reserveAttempt(user);
        assertThat(storage.get(user).getBlockedUntil()).isNotNull();

        service.releaseAttempt(user);

        assertThat(storage.get(user).getAttemptCount()).isEqualTo(2);
        assertThat(storage.get(user).getBlockedUntil()).isNull();
        // o usuário volta a poder tentar
        assertThat(service.reserveAttempt(user)).isEqualTo(3);
    }

    @Test
    @DisplayName("releaseAttempt of the only reservation removes the row")
    void shouldDeleteRowWhenLastReservationIsReleased() {
        UUID user = UUID.randomUUID();
        service.reserveAttempt(user);

        service.releaseAttempt(user);

        assertThat(storage.get(user)).isNull();
    }

    @Test
    @DisplayName("releaseAttempt without a row is a no-op")
    void shouldIgnoreReleaseWithoutRow() {
        service.releaseAttempt(UUID.randomUUID());
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("last failure 24h plus 1 second ago resets the counter to 1 with no block")
    void shouldResetCounterAfterMoreThan24Hours() {
        UUID user = UUID.randomUUID();
        failure(user);
        failure(user);
        failure(user);
        assertThat(storage.get(user).getBlockedUntil()).isNotNull();

        clock.advance(Duration.ofHours(24).plusSeconds(1));
        OptionalLong result = failure(user);

        assertThat(result).isEmpty();
        assertThat(storage.get(user).getAttemptCount()).isEqualTo(1);
        assertThat(storage.get(user).getBlockedUntil()).isNull();
        assertThat(storage.get(user).getFirstAttemptAt()).isEqualTo(clock.instant());
    }

    @Test
    @DisplayName("last failure exactly 24h ago keeps counting")
    void shouldKeepCountingAtExactly24Hours() {
        UUID user = UUID.randomUUID();
        failure(user);
        failure(user);

        clock.advance(Duration.ofHours(24));
        OptionalLong result = failure(user);

        assertThat(storage.get(user).getAttemptCount()).isEqualTo(3);
        assertThat(result).hasValue(60L);
    }

    @Test
    @DisplayName("recordSuccess deletes the stored row")
    void shouldDeleteRowOnSuccess() {
        UUID user = UUID.randomUUID();
        failure(user);
        failure(user);
        assertThat(storage.get(user)).isNotNull();

        service.recordSuccess(user);

        assertThat(storage.get(user)).isNull();
    }

    @Test
    @DisplayName("recordSuccess without a row is a no-op")
    void shouldIgnoreSuccessWithoutRow() {
        service.recordSuccess(UUID.randomUUID());
        verify(repository, never()).delete(any(JoinAttempt.class));
    }

    @Test
    @DisplayName("each user id is tracked in its own bucket")
    void shouldTrackUsersIndependently() {
        UUID blocked = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        failure(blocked);
        failure(blocked);
        failure(blocked);

        assertThatThrownBy(() -> service.reserveAttempt(blocked)).isInstanceOf(RateLimitedActionException.class);
        assertThat(service.reserveAttempt(other)).isEqualTo(1);
    }
}
