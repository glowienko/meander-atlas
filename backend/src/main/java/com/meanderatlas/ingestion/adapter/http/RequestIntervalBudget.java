package com.meanderatlas.ingestion.adapter.http;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

abstract sealed class RequestIntervalBudget
        permits OverpassRequestBudget, PhotonRequestBudget, GeoapifyCreditBudget {

    private final Clock clock;
    private final Duration interval;
    private Instant nextAllowedAt = Instant.MIN;

    RequestIntervalBudget(Clock clock, Duration interval) {
        this.clock = clock;
        this.interval = interval;
    }

    synchronized boolean tryAcquire() {
        Instant now = clock.instant();
        if (now.isBefore(nextAllowedAt)) {
            return false;
        }
        nextAllowedAt = now.plus(interval);
        return true;
    }
}
