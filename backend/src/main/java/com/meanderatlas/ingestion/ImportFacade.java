package com.meanderatlas.ingestion;

import com.meanderatlas.ingestion.application.GetImportStatus;
import com.meanderatlas.ingestion.application.ImportLocalDirectory;
import com.meanderatlas.ingestion.application.MaterializePendingCoordinateJobs;
import com.meanderatlas.ingestion.application.RequeueRetryableEnrichments;
import com.meanderatlas.ingestion.application.RunEnrichmentBatch;
import com.meanderatlas.ingestion.application.RunStartupIngestionSweep;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class ImportFacade {

    private final ImportLocalDirectory importLocalDirectory;
    private final GetImportStatus getImportStatus;
    private final MaterializePendingCoordinateJobs materializePendingCoordinateJobs;
    private final RunEnrichmentBatch runEnrichmentBatch;
    private final RunStartupIngestionSweep runStartupIngestionSweep;
    private final RequeueRetryableEnrichments requeueRetryableEnrichments;

    public ImportFacade(
            ImportLocalDirectory importLocalDirectory,
            GetImportStatus getImportStatus,
            MaterializePendingCoordinateJobs materializePendingCoordinateJobs,
            RunEnrichmentBatch runEnrichmentBatch,
            RunStartupIngestionSweep runStartupIngestionSweep,
            RequeueRetryableEnrichments requeueRetryableEnrichments) {
        this.importLocalDirectory = importLocalDirectory;
        this.getImportStatus = getImportStatus;
        this.materializePendingCoordinateJobs = materializePendingCoordinateJobs;
        this.runEnrichmentBatch = runEnrichmentBatch;
        this.runStartupIngestionSweep = runStartupIngestionSweep;
        this.requeueRetryableEnrichments = requeueRetryableEnrichments;
    }

    public LocalImportSummaryView importLocalDirectory(
            @Nullable String googleAccount, boolean force) {
        return importLocalDirectory.execute(googleAccount, force);
    }

    public ImportStatusView status() {
        return getImportStatus.execute();
    }

    public OfflineMaterializationSummaryView materializeOffline() {
        return materializePendingCoordinateJobs.execute();
    }

    public EnrichmentBatchResultView enrich(int limit, boolean dryRun) {
        return runEnrichmentBatch.runBatch(limit, dryRun);
    }

    public EnrichmentBatchResultView startEnrichmentDrain(int limit, boolean dryRun) {
        return runEnrichmentBatch.startDrain(limit, dryRun);
    }

    public void runStartupSweep() {
        runStartupIngestionSweep.execute();
    }

    public ResolutionRetryView retryRetryableEnrichments(boolean includeNoMatch) {
        int requeued = requeueRetryableEnrichments.executeNow();
        int noMatch = includeNoMatch ? requeueRetryableEnrichments.requeueNoMatchNow() : 0;
        return new ResolutionRetryView(requeued + noMatch);
    }
}
