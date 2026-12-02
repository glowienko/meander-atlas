package com.meanderatlas.ingestion.adapter.http;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.jspecify.annotations.Nullable;

final class GeoapifyCreditBudget extends RequestIntervalBudget {

    private final Clock clock;
    private final int dailyLimit;
    private @Nullable LocalDate countedDay;
    private int usedToday;

    GeoapifyCreditBudget(Clock clock, Duration interval, int dailyLimit) {
        super(clock, interval);
        this.clock = clock;
        this.dailyLimit = dailyLimit;
    }

    @Override
    synchronized boolean tryAcquire() {
        LocalDate today = today();
        if (!today.equals(countedDay)) {
            countedDay = today;
            usedToday = 0;
        }
        if (usedToday >= dailyLimit || !super.tryAcquire()) {
            return false;
        }
        usedToday++;
        return true;
    }

    synchronized void refund() {
        if (today().equals(countedDay) && usedToday > 0) {
            usedToday--;
        }
    }

    synchronized @Nullable Instant retryAfter() {
        if (usedToday < dailyLimit) {
            return null;
        }
        return today().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
