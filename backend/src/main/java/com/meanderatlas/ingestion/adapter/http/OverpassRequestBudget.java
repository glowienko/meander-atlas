package com.meanderatlas.ingestion.adapter.http;

import java.time.Clock;
import java.time.Duration;

final class OverpassRequestBudget extends RequestIntervalBudget {

    OverpassRequestBudget(Clock clock, Duration interval) {
        super(clock, interval);
    }
}
