package com.meanderatlas.ingestion.adapter.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.ingestion.SteppingClock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class GeoapifyCreditBudgetTest {

    @Test
    void enforcesTheMinimumIntervalWithoutSpendingDailyCredits() {
        SteppingClock clock = new SteppingClock();
        GeoapifyCreditBudget budget = new GeoapifyCreditBudget(clock, Duration.ofMillis(1100), 10);

        assertThat(budget.tryAcquire()).isTrue();
        clock.advance(Duration.ofMillis(1099));
        assertThat(budget.tryAcquire()).isFalse();
        clock.advance(Duration.ofMillis(1));
        assertThat(budget.tryAcquire()).isTrue();
    }

    @Test
    void deniesAfterTheDailyLimitAndResetsAtUtcMidnight() {
        SteppingClock clock = new SteppingClock();
        GeoapifyCreditBudget budget = new GeoapifyCreditBudget(clock, Duration.ZERO, 2);

        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isFalse();

        clock.advance(Duration.ofDays(1));

        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isFalse();
    }
}
