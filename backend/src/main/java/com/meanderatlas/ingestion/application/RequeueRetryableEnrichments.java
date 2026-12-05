package com.meanderatlas.ingestion.application;

import com.meanderatlas.ingestion.domain.source.EnrichmentJobRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.UserId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class RequeueRetryableEnrichments {

    private static final Logger LOG = LoggerFactory.getLogger(RequeueRetryableEnrichments.class);

    private final EnrichmentProperties properties;
    private final EnrichmentJobRepository enrichmentJobRepository;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public RequeueRetryableEnrichments(
            EnrichmentProperties properties,
            EnrichmentJobRepository enrichmentJobRepository,
            CurrentUserProvider currentUserProvider,
            Clock clock) {
        this.properties = properties;
        this.enrichmentJobRepository = enrichmentJobRepository;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    public int execute() {
        return execute(Duration.ofMinutes(properties.requeueCooldownMinutes()));
    }

    public int executeNow() {
        return execute(Duration.ZERO);
    }

    public int requeueNoMatchNow() {
        if (!properties.enabled()) {
            return 0;
        }
        UserId userId = currentUserProvider.currentUserId();
        int requeued = enrichmentJobRepository.requeueNoMatchJobs(userId, clock.instant());
        if (requeued > 0) {
            LOG.info("Requeued {} no-match resolution jobs", requeued);
        }
        return requeued;
    }

    public int execute(Duration minimumAge) {
        if (!properties.enabled()) {
            return 0;
        }
        UserId userId = currentUserProvider.currentUserId();
        Instant exhaustedBefore = clock.instant().minus(minimumAge);
        int requeued = enrichmentJobRepository.requeueRetryableJobs(userId, exhaustedBefore);
        if (requeued > 0) {
            LOG.info(
                    "Requeued {} transport-failed resolution jobs (minimumAge={})",
                    requeued,
                    minimumAge);
        }
        return requeued;
    }
}
