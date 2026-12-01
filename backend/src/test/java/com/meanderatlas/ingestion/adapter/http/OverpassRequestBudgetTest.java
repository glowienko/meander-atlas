package com.meanderatlas.ingestion.adapter.http;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class OverpassRequestBudgetTest {

    @Test
    void enforcesMinimumIntervalBetweenAcquisitions() {
        SteppingClock clock = new SteppingClock();
        OverpassRequestBudget budget = new OverpassRequestBudget(clock, Duration.ofMillis(2500));

        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isFalse();

        clock.advance(Duration.ofMillis(2499));
        assertThat(budget.tryAcquire()).isFalse();

        clock.advance(Duration.ofMillis(1));
        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isFalse();
    }

    @Test
    void allowsBackToBackCallsWhenIntervalIsZero() {
        OverpassRequestBudget budget = new OverpassRequestBudget(Clock.systemUTC(), Duration.ZERO);

        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isTrue();
    }

    private static final class SteppingClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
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
            return now;
        }
    }
}
