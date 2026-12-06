package com.meanderatlas.ingestion.application;

import static com.meanderatlas.ingestion.OpenCatalogTestData.properties;
import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.ingestion.SteppingClock;
import com.meanderatlas.ingestion.domain.source.ResolutionOutcome;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RequeueRetryableEnrichmentsTest {

    private static final UserId USER_ID =
            new UserId(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void requeuesOnlyTransportFailuresOlderThanTheCooldown() {
        SteppingClock clock = new SteppingClock();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        UUID transportFailureJob = skippedJob(jobRepo, ResolutionOutcome.TRANSPORT_FAILURE);
        UUID unmatchedJob = skippedJob(jobRepo, ResolutionOutcome.NO_MATCH);
        RequeueRetryableEnrichments requeue =
                new RequeueRetryableEnrichments(
                        properties(true, 25, 2), jobRepo, () -> USER_ID, clock);

        assertThat(requeue.execute()).isZero();
        assertThat(jobRepo.statusOf(transportFailureJob)).isEqualTo("SKIPPED");

        clock.advance(Duration.ofMinutes(31));

        assertThat(requeue.execute()).isEqualTo(1);
        assertThat(jobRepo.statusOf(transportFailureJob)).isEqualTo("PENDING");
        assertThat(jobRepo.attemptsOf(transportFailureJob)).isZero();
        assertThat(jobRepo.statusOf(unmatchedJob)).isEqualTo("SKIPPED");
        assertThat(jobRepo.outcomeOf(unmatchedJob)).isEqualTo("NO_MATCH");
    }

    @Test
    void requeuesImmediatelyWhenAskedExplicitly() {
        SteppingClock clock = new SteppingClock();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        UUID jobId = skippedJob(jobRepo, ResolutionOutcome.TRANSPORT_FAILURE);
        RequeueRetryableEnrichments requeue =
                new RequeueRetryableEnrichments(
                        properties(true, 25, 2), jobRepo, () -> USER_ID, clock);

        assertThat(requeue.executeNow()).isEqualTo(1);
        assertThat(jobRepo.statusOf(jobId)).isEqualTo("PENDING");
    }

    @Test
    void requeuesNoMatchJobsOnlyWhenAskedExplicitly() {
        SteppingClock clock = new SteppingClock();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        UUID noMatchJob = skippedJob(jobRepo, ResolutionOutcome.NO_MATCH);
        RequeueRetryableEnrichments requeue =
                new RequeueRetryableEnrichments(
                        properties(true, 25, 2), jobRepo, () -> USER_ID, clock);

        assertThat(requeue.executeNow()).isZero();
        assertThat(jobRepo.statusOf(noMatchJob)).isEqualTo("SKIPPED");

        assertThat(requeue.requeueNoMatchNow()).isEqualTo(1);
        assertThat(jobRepo.statusOf(noMatchJob)).isEqualTo("PENDING");
        assertThat(jobRepo.attemptsOf(noMatchJob)).isZero();
    }

    @Test
    void doesNothingWhenEnrichmentIsDisabled() {
        SteppingClock clock = new SteppingClock();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        skippedJob(jobRepo, ResolutionOutcome.TRANSPORT_FAILURE);
        RequeueRetryableEnrichments requeue =
                new RequeueRetryableEnrichments(
                        properties(false, 25, 2), jobRepo, () -> USER_ID, clock);

        assertThat(requeue.executeNow()).isZero();
        assertThat(requeue.requeueNoMatchNow()).isZero();
    }

    private static UUID skippedJob(FakeEnrichmentJobRepository jobRepo, ResolutionOutcome outcome) {
        UUID jobId = jobRepo.addPendingEnrichment(PlaceId.random());
        jobRepo.markJobSkipped(jobId, outcome.name(), outcome);
        return jobId;
    }
}
