package com.chronicles.ai.service;

import com.chronicles.ai.AiErrorCodes;
import com.chronicles.ai.config.AiProperties;
import com.chronicles.exception.RateLimitedActionException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiRateLimitServiceTest {

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant start) {
            this.current = start;
        }

        void advanceSeconds(long seconds) {
            this.current = this.current.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @Test
    void shouldEnforceSlidingWindowAndReleaseAfterOneMinute() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-06T01:00:00Z"));
        AiProperties props = new AiProperties();
        props.setAssistMaxPerMinute(3);
        AiRateLimitService service = new AiRateLimitService(clock, props);
        UUID userId = UUID.randomUUID();

        service.checkAndRecord(userId, AiRateLimitService.Action.ASSIST);
        clock.advanceSeconds(10);
        service.checkAndRecord(userId, AiRateLimitService.Action.ASSIST);
        clock.advanceSeconds(10);
        service.checkAndRecord(userId, AiRateLimitService.Action.ASSIST);

        assertThatThrownBy(() -> service.checkAndRecord(userId, AiRateLimitService.Action.ASSIST))
                .isInstanceOf(RateLimitedActionException.class)
                .satisfies(ex -> {
                    RateLimitedActionException rle = (RateLimitedActionException) ex;
                    assertThat(rle.getCode()).isEqualTo(AiErrorCodes.RATE_LIMITED);
                    assertThat(rle.getRetryAfterSeconds()).isBetween(39L, 42L);
                });

        // Avança além de 60s da primeira requisição: janela abre novamente
        clock.advanceSeconds(41);
        service.checkAndRecord(userId, AiRateLimitService.Action.ASSIST);
    }

    @Test
    void shouldEvictExpiredBuckets() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-06T01:00:00Z"));
        AiProperties props = new AiProperties();
        AiRateLimitService service = new AiRateLimitService(clock, props);

        service.checkAndRecord(UUID.randomUUID(), AiRateLimitService.Action.TEST);
        assertThat(service.activeBucketCount()).isEqualTo(1);

        clock.advanceSeconds(65);
        service.evictExpiredEntries(clock.instant().minusSeconds(60));
        assertThat(service.activeBucketCount()).isZero();
    }
}
