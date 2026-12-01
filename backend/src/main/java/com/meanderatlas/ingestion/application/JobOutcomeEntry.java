package com.meanderatlas.ingestion.application;

import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentLookupOutcome;
import com.meanderatlas.ingestion.domain.source.EnrichmentJobRepository.ClaimedResolutionJob;
import com.meanderatlas.ingestion.domain.source.ResolutionOutcome;
import org.jspecify.annotations.Nullable;

record JobOutcomeEntry(
        ClaimedResolutionJob job,
        @Nullable ImportedPlaceDraft draft,
        EnrichmentLookupOutcome outcome,
        ResolutionOutcome noMatchOutcome) {

    static JobOutcomeEntry anchored(ClaimedResolutionJob job, EnrichmentLookupOutcome outcome) {
        return new JobOutcomeEntry(job, null, outcome, ResolutionOutcome.NO_MATCH);
    }

    static JobOutcomeEntry unresolved(
            ClaimedResolutionJob job,
            @Nullable ImportedPlaceDraft draft,
            String reason,
            ResolutionOutcome noMatchOutcome) {
        return new JobOutcomeEntry(
                job, draft, new EnrichmentLookupOutcome.NoMatch(reason), noMatchOutcome);
    }
}
