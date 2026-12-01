package com.meanderatlas.ingestion.adapter.http;

import java.time.Clock;
import java.time.Duration;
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
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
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
}
