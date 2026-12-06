package com.meanderatlas.ingestion.adapter.web;

import com.meanderatlas.ingestion.EnrichmentBatchResultView;
import com.meanderatlas.ingestion.ImportStatusView;
import com.meanderatlas.ingestion.LocalImportSummaryView;
import com.meanderatlas.ingestion.OfflineMaterializationSummaryView;
import com.meanderatlas.ingestion.ResolutionRetryView;
import com.meanderatlas.ingestion.application.GetImportStatus;
import com.meanderatlas.ingestion.application.ImportLocalDirectory;
import com.meanderatlas.ingestion.application.MaterializePendingCoordinateJobs;
import com.meanderatlas.ingestion.application.RequeueRetryableEnrichments;
import com.meanderatlas.ingestion.application.RunEnrichmentBatch;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/imports")
class ImportController {

    private final ImportLocalDirectory importLocalDirectory;
    private final GetImportStatus getImportStatus;
    private final MaterializePendingCoordinateJobs materializePendingCoordinateJobs;
    private final RunEnrichmentBatch runEnrichmentBatch;
    private final RequeueRetryableEnrichments requeueRetryableEnrichments;

    ImportController(
            ImportLocalDirectory importLocalDirectory,
            GetImportStatus getImportStatus,
            MaterializePendingCoordinateJobs materializePendingCoordinateJobs,
            RunEnrichmentBatch runEnrichmentBatch,
            RequeueRetryableEnrichments requeueRetryableEnrichments) {
        this.importLocalDirectory = importLocalDirectory;
        this.getImportStatus = getImportStatus;
        this.materializePendingCoordinateJobs = materializePendingCoordinateJobs;
        this.runEnrichmentBatch = runEnrichmentBatch;
        this.requeueRetryableEnrichments = requeueRetryableEnrichments;
    }

    @PostMapping(path = "/local", produces = MediaType.APPLICATION_JSON_VALUE)
    LocalImportSummaryView importLocal(
            @RequestParam(required = false) @Nullable String googleAccount,
            @RequestParam(defaultValue = "false") boolean force) {
        return importLocalDirectory.execute(googleAccount, force);
    }

    @GetMapping(path = "/status", produces = MediaType.APPLICATION_JSON_VALUE)
    ImportStatusView status() {
        return getImportStatus.execute();
    }

    @PostMapping(path = "/materialize-offline", produces = MediaType.APPLICATION_JSON_VALUE)
    OfflineMaterializationSummaryView materializeOffline() {
        return materializePendingCoordinateJobs.execute();
    }

    @PostMapping(path = "/enrich", produces = MediaType.APPLICATION_JSON_VALUE)
    EnrichmentBatchResultView enrich(
            @RequestParam(defaultValue = "50") @Min(1) @Max(500) int limit,
            @RequestParam(defaultValue = "false") boolean dryRun,
            @RequestParam(defaultValue = "false") boolean background) {
        return background
                ? runEnrichmentBatch.startDrain(limit, dryRun)
                : runEnrichmentBatch.runBatch(limit, dryRun);
    }

    @PostMapping(path = "/enrichment/retry", produces = MediaType.APPLICATION_JSON_VALUE)
    ResolutionRetryView retryRetryableEnrichments(
            @RequestParam(defaultValue = "false") boolean includeNoMatch) {
        return requeueRetryableEnrichments.retry(includeNoMatch);
    }
}
