package com.meanderatlas.ingestion.application;

import static com.meanderatlas.ingestion.OpenCatalogTestData.properties;
import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.ingestion.ResolutionRetryView;
import com.meanderatlas.ingestion.domain.source.EnrichmentJobRepository;
import com.meanderatlas.ingestion.domain.source.ResolutionOutcome;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class RequeueRetryableEnrichmentsTest {

    private static final UserId USER_ID =
            new UserId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final Instant NOW = Instant.parse("2026-12-06T12:00:00Z");

    @Test
    void computesCooldownCutoffAndCombinesRetryOutcomes() {
        RecordingJobRepository repo = new RecordingJobRepository();
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        RequeueRetryableEnrichments requeue =
                new RequeueRetryableEnrichments(
                        properties(true, 25, 2), repo, () -> USER_ID, fixedClock);

        assertThat(requeue.execute()).isEqualTo(2);
        assertThat(repo.calls)
                .containsExactly(
                        new RequeueCall(
                                ResolutionOutcome.TRANSPORT_FAILURE,
                                Instant.parse("2026-12-06T11:30:00Z")));

        repo.calls.clear();
        ResolutionRetryView transportOnly = requeue.retry(false);
        assertThat(transportOnly.requeuedJobCount()).isEqualTo(2);
        assertThat(repo.calls)
                .containsExactly(new RequeueCall(ResolutionOutcome.TRANSPORT_FAILURE, NOW));

        repo.calls.clear();
        ResolutionRetryView withNoMatch = requeue.retry(true);
        assertThat(withNoMatch.requeuedJobCount()).isEqualTo(3);
        assertThat(repo.calls)
                .containsExactly(
                        new RequeueCall(ResolutionOutcome.TRANSPORT_FAILURE, NOW),
                        new RequeueCall(ResolutionOutcome.NO_MATCH, NOW));
    }

    @Test
    void shortCircuitsWhenEnrichmentIsDisabled() {
        RecordingJobRepository repo = new RecordingJobRepository();
        RequeueRetryableEnrichments requeue =
                new RequeueRetryableEnrichments(
                        properties(false, 25, 2),
                        repo,
                        () -> USER_ID,
                        Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(requeue.retry(true).requeuedJobCount()).isZero();
        assertThat(repo.calls).isEmpty();
    }

    private record RequeueCall(ResolutionOutcome outcome, Instant exhaustedBefore) {}

    private static final class RecordingJobRepository implements EnrichmentJobRepository {

        private final List<RequeueCall> calls = new ArrayList<>();

        @Override
        public int requeueSkippedJobs(
                UserId userId, ResolutionOutcome outcome, Instant exhaustedBefore) {
            calls.add(new RequeueCall(outcome, exhaustedBefore));
            return outcome == ResolutionOutcome.TRANSPORT_FAILURE ? 2 : 1;
        }

        @Override
        public List<PendingCoordinateJob> findPendingCoordinateLookups(
                UserId userId, @Nullable UUID afterJobId, int limit) {
            return List.of();
        }

        @Override
        public void markCoordinateJobCompleted(UUID jobId, PlaceId placeId) {}

        @Override
        public int countPendingCoordinateLookups(UserId userId) {
            return 0;
        }

        @Override
        public int enqueueOpenCatalogEnrichments(UserId userId, List<PlaceId> placeIds) {
            return 0;
        }

        @Override
        public List<ClaimedResolutionJob> claimPendingEnrichmentJobs(UserId userId, int limit) {
            return List.of();
        }

        @Override
        public void markJobCompleted(UUID jobId, @Nullable PlaceId placeId) {}

        @Override
        public void markJobFailed(UUID jobId, String error, Instant nextRunAt) {}

        @Override
        public void markJobDeferred(UUID jobId, String reason, Instant nextRunAt) {}

        @Override
        public void markJobSkipped(UUID jobId, String reason, ResolutionOutcome outcome) {}

        @Override
        public void releaseDryRunClaims(List<UUID> jobIds) {}

        @Override
        public int countRemainingPendingJobs(UserId userId) {
            return 0;
        }

        @Override
        public int countClaimablePendingJobs(UserId userId) {
            return 0;
        }
    }
}
