package com.meanderatlas.ingestion.adapter.web;

import com.meanderatlas.ingestion.EnrichmentBatchResultView;
import com.meanderatlas.ingestion.ImportFacade;
import com.meanderatlas.ingestion.ImportStatusView;
import com.meanderatlas.ingestion.LocalImportSummaryView;
import com.meanderatlas.ingestion.OfflineMaterializationSummaryView;
import com.meanderatlas.ingestion.ResolutionRetryView;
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

    private final ImportFacade importFacade;

    ImportController(ImportFacade importFacade) {
        this.importFacade = importFacade;
    }

    @PostMapping(path = "/local", produces = MediaType.APPLICATION_JSON_VALUE)
    LocalImportSummaryView importLocal(
            @RequestParam(required = false) @Nullable String googleAccount,
            @RequestParam(defaultValue = "false") boolean force) {
        return importFacade.importLocalDirectory(googleAccount, force);
    }

    @GetMapping(path = "/status", produces = MediaType.APPLICATION_JSON_VALUE)
    ImportStatusView status() {
        return importFacade.status();
    }

    @PostMapping(path = "/materialize-offline", produces = MediaType.APPLICATION_JSON_VALUE)
    OfflineMaterializationSummaryView materializeOffline() {
        return importFacade.materializeOffline();
    }

    @PostMapping(path = "/enrich", produces = MediaType.APPLICATION_JSON_VALUE)
    EnrichmentBatchResultView enrich(
            @RequestParam(defaultValue = "50") @Min(1) @Max(500) int limit,
            @RequestParam(defaultValue = "false") boolean dryRun,
            @RequestParam(defaultValue = "false") boolean background) {
        return background
                ? importFacade.startEnrichmentDrain(limit, dryRun)
                : importFacade.enrich(limit, dryRun);
    }

    @PostMapping(path = "/enrichment/retry", produces = MediaType.APPLICATION_JSON_VALUE)
    ResolutionRetryView retryRetryableEnrichments(
            @RequestParam(defaultValue = "false") boolean includeNoMatch) {
        return importFacade.retryRetryableEnrichments(includeNoMatch);
    }
}
