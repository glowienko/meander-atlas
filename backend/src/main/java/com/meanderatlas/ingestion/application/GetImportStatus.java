package com.meanderatlas.ingestion.application;

import com.meanderatlas.ingestion.ImportStatusView;
import com.meanderatlas.ingestion.domain.source.ImportRepository;
import com.meanderatlas.ingestion.domain.source.ImportStatusSummary;
import com.meanderatlas.shared.CurrentUserProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GetImportStatus {

    private final ImportRepository importRepository;
    private final CurrentUserProvider currentUserProvider;
    private final RunEnrichmentBatch runEnrichmentBatch;
    private final EnrichmentProperties enrichmentProperties;

    public GetImportStatus(
            ImportRepository importRepository,
            CurrentUserProvider currentUserProvider,
            RunEnrichmentBatch runEnrichmentBatch,
            EnrichmentProperties enrichmentProperties) {
        this.importRepository = importRepository;
        this.currentUserProvider = currentUserProvider;
        this.runEnrichmentBatch = runEnrichmentBatch;
        this.enrichmentProperties = enrichmentProperties;
    }

    @Transactional(readOnly = true)
    public ImportStatusView execute() {
        ImportStatusSummary summary =
                importRepository.fetchStatus(currentUserProvider.currentUserId());
        boolean enrichmentActive =
                isEnrichmentActive(
                        enrichmentProperties.enabled(),
                        enrichmentProperties.autoDrain(),
                        runEnrichmentBatch.isRunning(),
                        summary.pendingEnrichmentCount() + summary.pendingCoordinateLookupCount());
        return new ImportStatusView(
                summary.pendingResolutionCount(),
                summary.pendingCoordinateLookupCount(),
                summary.pendingEnrichmentCount(),
                summary.enrichedPlaceCount(),
                summary.approximatePlaceCount(),
                summary.failedOrUnresolvableCount(),
                summary.retryableFailureCount(),
                enrichmentActive,
                summary.completedBatches(),
                summary.accounts(),
                summary.lastImportedAt());
    }

    static boolean isEnrichmentActive(
            boolean enabled, boolean autoDrain, boolean running, int pendingCount) {
        return enabled && (running || (autoDrain && pendingCount > 0));
    }
}
