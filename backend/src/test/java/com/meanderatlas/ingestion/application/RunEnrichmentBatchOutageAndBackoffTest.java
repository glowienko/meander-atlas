package com.meanderatlas.ingestion.application;

import static com.meanderatlas.ingestion.OpenCatalogTestData.OVERPASS_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.properties;
import static com.meanderatlas.ingestion.OpenCatalogTestData.propertiesWithOverpass;
import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.atlas.application.FakeAtlasPlaceRepository;
import com.meanderatlas.ingestion.EnrichmentBatchResultView;
import com.meanderatlas.ingestion.SteppingClock;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentProvider;
import com.meanderatlas.shared.PlaceId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RunEnrichmentBatchOutageAndBackoffTest extends RunEnrichmentBatchTestSupport {

    @Test
    void defersGeoapifyRateLimitedJobsWithoutBurningAttempts() {
        SteppingClock clock = new SteppingClock();
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();
        PlaceId placeId = insertApproxPlace(placeRepo, "Geoapify Budget Spot");
        UUID jobId = jobRepo.addPendingEnrichment(placeId);
        catalogPort.anchoredOutcomes.put(
                placeId,
                new OpenPoiCatalogPort.EnrichmentLookupOutcome.RateLimited(
                        EnrichmentProvider.GEOAPIFY));
        RunEnrichmentBatch runner =
                createRunner(
                        propertiesWithOverpass(OVERPASS_URL, OVERPASS_URL, 2500, 1100, 1750),
                        placeRepo,
                        jobRepo,
                        catalogPort,
                        clock);

        EnrichmentBatchResultView result = runner.runBatch(10, false);

        assertThat(result.deferredCount()).isEqualTo(1);
        assertThat(result.failedCount()).isZero();
        assertThat(result.skippedCount()).isZero();
        assertThat(jobRepo.statusOf(jobId)).isEqualTo("PENDING");
        assertThat(jobRepo.attemptsOf(jobId)).isZero();
        assertThat(jobRepo.outcomeOf(jobId)).isNull();
        assertThat(jobRepo.lastErrorOf(jobId)).contains("geoapify");
        assertThat(jobRepo.nextRunAtOf(jobId)).isEqualTo(clock.instant().plusMillis(1750));
    }

    @Test
    void defersUnavailableProviderJobsWithACooldownWithoutBurningAttempts() {
        SteppingClock clock = new SteppingClock();
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();
        PlaceId placeId = insertApproxPlace(placeRepo, "Provider Outage Spot");
        UUID jobId = jobRepo.addPendingEnrichment(placeId);
        catalogPort.anchoredOutcomes.put(
                placeId,
                new OpenPoiCatalogPort.EnrichmentLookupOutcome.Unavailable(
                        EnrichmentProvider.OVERPASS, clock.instant().plusSeconds(300)));
        RunEnrichmentBatch runner =
                createRunner(
                        propertiesWithOverpass(OVERPASS_URL, OVERPASS_URL, 2500, 1100),
                        placeRepo,
                        jobRepo,
                        catalogPort,
                        clock);

        EnrichmentBatchResultView result = runner.runBatch(10, false);

        assertThat(result.deferredCount()).isEqualTo(1);
        assertThat(result.failedCount()).isZero();
        assertThat(jobRepo.statusOf(jobId)).isEqualTo("PENDING");
        assertThat(jobRepo.attemptsOf(jobId)).isZero();
        assertThat(jobRepo.outcomeOf(jobId)).isNull();
        assertThat(jobRepo.lastErrorOf(jobId)).contains("unavailable");
        assertThat(jobRepo.nextRunAtOf(jobId)).isEqualTo(clock.instant().plusSeconds(300));
    }

    @Test
    void defersGeoapifyDailyQuotaExhaustionUntilTheNextUtcMidnight() {
        SteppingClock clock = new SteppingClock();
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();
        PlaceId placeId = insertApproxPlace(placeRepo, "Quota Spot");
        UUID jobId = jobRepo.addPendingEnrichment(placeId);
        Instant nextMidnight = Instant.parse("2026-01-02T00:00:00Z");
        catalogPort.anchoredOutcomes.put(
                placeId,
                new OpenPoiCatalogPort.EnrichmentLookupOutcome.RateLimited(
                        EnrichmentProvider.GEOAPIFY, nextMidnight));
        RunEnrichmentBatch runner =
                createRunner(
                        propertiesWithOverpass(OVERPASS_URL, OVERPASS_URL, 2500, 1100, 1750),
                        placeRepo,
                        jobRepo,
                        catalogPort,
                        clock);

        EnrichmentBatchResultView result = runner.runBatch(10, false);

        assertThat(result.deferredCount()).isEqualTo(1);
        assertThat(result.failedCount()).isZero();
        assertThat(jobRepo.statusOf(jobId)).isEqualTo("PENDING");
        assertThat(jobRepo.attemptsOf(jobId)).isZero();
        assertThat(jobRepo.nextRunAtOf(jobId)).isEqualTo(nextMidnight);
        clock.advance(Duration.ofSeconds(5));
        assertThat(jobRepo.countClaimablePendingJobs(USER_ID)).isZero();

        clock.advance(Duration.ofHours(24));

        assertThat(jobRepo.countClaimablePendingJobs(USER_ID)).isEqualTo(1);
    }

    @Test
    void geoapifyRateLimitsStopTheDrainInsteadOfSweepingTheBacklog() throws InterruptedException {
        SteppingClock clock = new SteppingClock();
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();

        List<UUID> jobIds =
                java.util.stream.IntStream.range(0, 5)
                        .mapToObj(i -> {
                            PlaceId placeId = insertApproxPlace(placeRepo, "Geoapify Spot " + i);
                            catalogPort.anchoredOutcomes.put(
                                    placeId,
                                    new OpenPoiCatalogPort.EnrichmentLookupOutcome.RateLimited(
                                            EnrichmentProvider.GEOAPIFY));
                            return jobRepo.addPendingEnrichment(placeId);
                        })
                        .toList();

        RunEnrichmentBatch runner =
                createRunner(
                        propertiesWithOverpass(OVERPASS_URL, OVERPASS_URL, 2500, 1100, 1750),
                        placeRepo,
                        jobRepo,
                        catalogPort,
                        clock);

        EnrichmentBatchResultView started = runner.startDrain(2, false);
        assertThat(started.startedInBackground()).isTrue();
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (runner.isRunning() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }

        assertThat(runner.isRunning()).isFalse();
        assertThat(jobIds.stream().filter(id -> jobRepo.lastErrorOf(id) != null).count())
                .isEqualTo(2);
        assertThat(jobIds.stream().allMatch(id -> jobRepo.attemptsOf(id) == 0)).isTrue();
        assertThat(jobRepo.countClaimablePendingJobs(USER_ID)).isEqualTo(3);
        runner.onShutdown();
    }

    @Test
    void startBackgroundDrainIfEnabledSkipsEmptyQueueAndStartsWhenPending() {
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository();
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();
        RunEnrichmentBatch enabledRunner =
                createRunner(properties(true, 2, 2), placeRepo, jobRepo, catalogPort);

        assertThat(enabledRunner.startBackgroundDrainIfEnabled()).isFalse();

        PlaceId placeId = insertApproxPlace(placeRepo, "Wawel Castle");
        jobRepo.addPendingEnrichment(placeId);
        catalogPort.anchoredOutcomes.put(placeId, wawelMatch());

        assertThat(enabledRunner.startBackgroundDrainIfEnabled()).isTrue();
    }

    @Test
    void returnsRateLimitedJobsToTheQueueWithProviderAwareDeferralDelay() {
        SteppingClock clock = new SteppingClock();
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();
        PlaceId photonPlaceId = insertApproxPlace(placeRepo, "Photon Budget Spot");
        PlaceId overpassPlaceId = insertApproxPlace(placeRepo, "Overpass Budget Spot");
        UUID photonJobId = jobRepo.addPendingEnrichment(photonPlaceId);
        UUID overpassJobId = jobRepo.addPendingEnrichment(overpassPlaceId);
        catalogPort.anchoredOutcomes.put(
                photonPlaceId,
                new OpenPoiCatalogPort.EnrichmentLookupOutcome.RateLimited(
                        EnrichmentProvider.PHOTON));
        catalogPort.anchoredOutcomes.put(
                overpassPlaceId,
                new OpenPoiCatalogPort.EnrichmentLookupOutcome.RateLimited(
                        EnrichmentProvider.OVERPASS));

        RunEnrichmentBatch runner =
                createRunner(
                        propertiesWithOverpass(OVERPASS_URL, OVERPASS_URL, 2500, 1100),
                        placeRepo,
                        jobRepo,
                        catalogPort,
                        clock);

        EnrichmentBatchResultView result = runner.runBatch(10, false);

        assertThat(result.deferredCount()).isEqualTo(2);
        assertThat(result.failedCount()).isZero();
        assertThat(result.skippedCount()).isZero();
        assertThat(result.remainingPendingCount()).isEqualTo(2);
        assertThat(jobRepo.statusOf(photonJobId)).isEqualTo("PENDING");
        assertThat(jobRepo.attemptsOf(photonJobId)).isZero();
        assertThat(jobRepo.outcomeOf(photonJobId)).isNull();
        assertThat(jobRepo.nextRunAtOf(photonJobId)).isEqualTo(clock.instant().plusMillis(1100));
        assertThat(jobRepo.statusOf(overpassJobId)).isEqualTo("PENDING");
        assertThat(jobRepo.attemptsOf(overpassJobId)).isZero();
        assertThat(jobRepo.nextRunAtOf(overpassJobId)).isEqualTo(clock.instant().plusMillis(2500));
    }

    @Test
    void startDrainStopsImmediatelyWhenABatchHasDeferredJobsInsteadOfSweepingBacklog()
            throws InterruptedException {
        SteppingClock clock = new SteppingClock();
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();

        List<UUID> jobIds =
                java.util.stream.IntStream.range(0, 5)
                        .mapToObj(i -> {
                            PlaceId placeId = insertApproxPlace(placeRepo, "Spot " + i);
                            catalogPort.anchoredOutcomes.put(
                                    placeId,
                                    new OpenPoiCatalogPort.EnrichmentLookupOutcome.RateLimited(
                                            EnrichmentProvider.OVERPASS));
                            return jobRepo.addPendingEnrichment(placeId);
                        })
                        .toList();

        RunEnrichmentBatch runner =
                createRunner(
                        propertiesWithOverpass(OVERPASS_URL, OVERPASS_URL, 2500, 1100),
                        placeRepo,
                        jobRepo,
                        catalogPort,
                        clock);

        EnrichmentBatchResultView started = runner.startDrain(2, false);
        assertThat(started.startedInBackground()).isTrue();
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (runner.isRunning() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }

        assertThat(runner.isRunning()).isFalse();
        long deferredCount = jobIds.stream().filter(id -> jobRepo.lastErrorOf(id) != null).count();
        assertThat(deferredCount).isEqualTo(2);
        assertThat(jobRepo.countClaimablePendingJobs(USER_ID)).isEqualTo(3);
        runner.onShutdown();
    }

    @Test
    void startDrainStopsAfterOneBatchWhenEveryProviderIsUnavailable() throws InterruptedException {
        SteppingClock clock = new SteppingClock();
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();

        List<UUID> jobIds =
                java.util.stream.IntStream.range(0, 5)
                        .mapToObj(i -> {
                            PlaceId placeId = insertApproxPlace(placeRepo, "Outage Spot " + i);
                            catalogPort.anchoredOutcomes.put(
                                    placeId,
                                    new OpenPoiCatalogPort.EnrichmentLookupOutcome.Unavailable(
                                            EnrichmentProvider.OVERPASS,
                                            clock.instant().plusSeconds(300)));
                            return jobRepo.addPendingEnrichment(placeId);
                        })
                        .toList();

        RunEnrichmentBatch runner =
                createRunner(
                        propertiesWithOverpass(OVERPASS_URL, OVERPASS_URL, 2500, 1100),
                        placeRepo,
                        jobRepo,
                        catalogPort,
                        clock);

        EnrichmentBatchResultView started = runner.startDrain(2, false);
        assertThat(started.startedInBackground()).isTrue();
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (runner.isRunning() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }

        assertThat(runner.isRunning()).isFalse();
        assertThat(jobIds.stream().filter(id -> jobRepo.lastErrorOf(id) != null).count())
                .isEqualTo(2);
        assertThat(jobIds.stream().allMatch(id -> jobRepo.attemptsOf(id) == 0)).isTrue();
        assertThat(jobRepo.countClaimablePendingJobs(USER_ID)).isEqualTo(3);
        runner.onShutdown();
    }

    @Test
    void startBackgroundDrainIfEnabledWaitsForBackoffInsteadOfSpinning() {
        SteppingClock clock = new SteppingClock();
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();
        PlaceId placeId = insertApproxPlace(placeRepo, "Backoff Spot");
        UUID jobId = jobRepo.addPendingEnrichment(placeId);
        catalogPort.anchoredOutcomes.put(
                placeId,
                new OpenPoiCatalogPort.EnrichmentLookupOutcome.TransientFailure("Overpass 504"));
        RunEnrichmentBatch runner =
                createRunner(
                        propertiesWithOverpass(OVERPASS_URL, OVERPASS_URL, 2500, 1100),
                        placeRepo,
                        jobRepo,
                        catalogPort,
                        clock);

        EnrichmentBatchResultView batch = runner.runBatch(10, false);

        assertThat(batch.failedCount()).isEqualTo(1);
        assertThat(batch.remainingPendingCount()).isEqualTo(1);
        assertThat(jobRepo.statusOf(jobId)).isEqualTo("FAILED");
        assertThat(runner.startBackgroundDrainIfEnabled()).isFalse();

        clock.advance(Duration.ofSeconds(31));

        assertThat(runner.startBackgroundDrainIfEnabled()).isTrue();
        runner.onShutdown();
    }
}
