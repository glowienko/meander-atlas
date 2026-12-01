package com.meanderatlas.ingestion.adapter.http;

import java.time.Clock;
import java.time.Duration;

final class PhotonRequestBudget extends RequestIntervalBudget {

    PhotonRequestBudget(Clock clock, Duration interval) {
        super(clock, interval);
    }
}
