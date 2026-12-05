package com.meanderatlas.ingestion.application;

import com.meanderatlas.ingestion.domain.source.EnrichmentJobRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.UserId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class RunStartupIngestionSweep {

    private static final Logger LOG = LoggerFactory.getLogger(RunStartupIngestionSweep.class);

    private final EnrichmentJobRepository enrichmentJobRepository;
    private final MaterializePendingCoordinateJobs materializePendingCoordinateJobs;
    private final BackfillHeuristicCategories backfillHeuristicCategories;
    private final RunEnrichmentBatch runEnrichmentBatch;
    private final CurrentUserProvider currentUserProvider;
    private final boolean autoDrain;

    public RunStartupIngestionSweep(
            EnrichmentJobRepository enrichmentJobRepository,
            MaterializePendingCoordinateJobs materializePendingCoordinateJobs,
            BackfillHeuristicCategories backfillHeuristicCategories,
            RunEnrichmentBatch runEnrichmentBatch,
            CurrentUserProvider currentUserProvider,
            @Value("${app.enrichment.auto-drain:true}") boolean autoDrain) {
        this.enrichmentJobRepository = enrichmentJobRepository;
        this.materializePendingCoordinateJobs = materializePendingCoordinateJobs;
        this.backfillHeuristicCategories = backfillHeuristicCategories;
        this.runEnrichmentBatch = runEnrichmentBatch;
        this.currentUserProvider = currentUserProvider;
        this.autoDrain = autoDrain;
    }

    public void execute() {
        UserId userId = currentUserProvider.currentUserId();
        int pendingLookups = enrichmentJobRepository.countPendingCoordinateLookups(userId);
        if (pendingLookups > 0) {
            LOG.info(
                    "Startup sweep found {} legacy pending coordinate lookups; materializing offline",
                    pendingLookups);
            materializePendingCoordinateJobs.execute();
        }
        backfillHeuristicCategories.execute();
        boolean started = autoDrain && runEnrichmentBatch.startBackgroundDrainIfEnabled();
        if (started) {
            LOG.info("Startup sweep resumed background open-catalog enrichment");
        }
    }
}
