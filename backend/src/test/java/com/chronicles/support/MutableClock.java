package com.chronicles.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Test double for {@link Clock} that allows moving time forward deterministically.
 * Shared by the tests that exercise time-based rules (rate limits, invite expiry).
 */
public class MutableClock extends Clock {

    private Instant currentInstant;
    private final ZoneOffset zone;

    public MutableClock(Instant startInstant, ZoneOffset zone) {
        this.currentInstant = startInstant;
        this.zone = zone;
    }

    public void advance(Duration duration) {
        this.currentInstant = this.currentInstant.plus(duration);
    }

    public void setInstant(Instant instant) {
        this.currentInstant = instant;
    }

    @Override
    public ZoneOffset getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return new MutableClock(currentInstant, (ZoneOffset) zone);
    }

    @Override
    public Instant instant() {
        return currentInstant;
    }
}
