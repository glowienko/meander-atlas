package com.meanderatlas.ingestion.adapter.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.ingestion.SteppingClock;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class RequestIntervalBudgetTest {

    @Test
    void enforcesMinimumIntervalBetweenAcquisitions() {
        SteppingClock clock = new SteppingClock();
        RequestIntervalBudget budget = new RequestIntervalBudget(clock, Duration.ofMillis(2500));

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
        RequestIntervalBudget budget = new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO);

        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isTrue();
    }
}
