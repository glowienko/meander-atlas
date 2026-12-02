package com.meanderatlas.ingestion.adapter.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.ingestion.SteppingClock;
import java.time.Duration;
import java.time.Instant;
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

    @Test
    void reportsTheNextUtcMidnightOnlyAfterTheDailyLimitIsSpent() {
        SteppingClock clock = new SteppingClock();
        GeoapifyCreditBudget budget = new GeoapifyCreditBudget(clock, Duration.ofMillis(1100), 1);

        assertThat(budget.retryAfter()).isNull();
        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isFalse();
        assertThat(budget.retryAfter()).isEqualTo(Instant.parse("2026-01-02T00:00:00Z"));
    }

    @Test
    void refundsCreditsForRequestsThatNeverReachedTheProvider() {
        SteppingClock clock = new SteppingClock();
        GeoapifyCreditBudget budget = new GeoapifyCreditBudget(clock, Duration.ZERO, 2);

        assertThat(budget.tryAcquire()).isTrue();
        budget.refund();
        budget.refund();

        assertThat(budget.retryAfter()).isNull();
        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isTrue();
        assertThat(budget.tryAcquire()).isFalse();
    }
}
