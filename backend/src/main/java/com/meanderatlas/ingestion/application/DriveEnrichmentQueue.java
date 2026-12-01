package com.meanderatlas.ingestion.application;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        name = "app.enrichment.auto-drain",
        havingValue = "true",
        matchIfMissing = true)
public class DriveEnrichmentQueue {

    private final RunEnrichmentBatch runEnrichmentBatch;
    private final RequeueRetryableEnrichments requeueRetryableEnrichments;

    public DriveEnrichmentQueue(
            RunEnrichmentBatch runEnrichmentBatch,
            RequeueRetryableEnrichments requeueRetryableEnrichments) {
        this.runEnrichmentBatch = runEnrichmentBatch;
        this.requeueRetryableEnrichments = requeueRetryableEnrichments;
    }

    @Scheduled(
            fixedDelayString = "${app.enrichment.drain-poll-interval-ms:5000}",
            initialDelayString = "${app.enrichment.drain-poll-interval-ms:5000}")
    public void drainQueue() {
        runEnrichmentBatch.startBackgroundDrainIfEnabled();
    }

    @Scheduled(
            fixedDelayString = "${app.enrichment.requeue-poll-interval-ms:900000}",
            initialDelayString = "${app.enrichment.requeue-poll-interval-ms:900000}")
    public void requeueRetryableFailures() {
        requeueRetryableEnrichments.execute();
    }
}
