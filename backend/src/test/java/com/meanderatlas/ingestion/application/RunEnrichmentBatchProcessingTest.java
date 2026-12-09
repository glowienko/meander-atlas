package com.meanderatlas.ingestion.application;

import static com.meanderatlas.ingestion.OpenCatalogTestData.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.atlas.application.InMemoryAtlasStore;
import com.meanderatlas.ingestion.EnrichmentBatchResultView;
import com.meanderatlas.ingestion.SteppingClock;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort;
import com.meanderatlas.ingestion.domain.source.EnrichmentJobRepository.PendingCoordinateJob;
import com.meanderatlas.ingestion.domain.source.ImportRecordKind;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class RunEnrichmentBatchProcessingTest extends RunEnrichmentBatchTestSupport {

    @Test
    void returnsEarlyWhenDisabled() {
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository();
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();
        RunEnrichmentBatch disabledRunner =
                createRunner(properties(false, 2, 2), store, jobRepo, catalogPort);

        PlaceId placeId = insertApproxPlace(store, "Wawel Castle");
        jobRepo.addPendingEnrichment(placeId);

        EnrichmentBatchResultView result = disabledRunner.runBatch(10, false);
        assertThat(result.enabled()).isFalse();
        assertThat(result.claimedCount()).isZero();
        assertThat(result.remainingPendingCount()).isEqualTo(1);
        assertThat(disabledRunner.startBackgroundDrainIfEnabled()).isFalse();
    }

    @Test
    void appliesMatchesSkipsMissesAndSchedulesRetryForTransientFailures() {
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository();
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();

        PlaceId matchPlaceId = insertApproxPlace(store, "Wawel Royal Castle");
        UUID matchJobId = jobRepo.addPendingEnrichment(matchPlaceId);

        PlaceId retryPlaceId = insertApproxPlace(store, "Retry Spot");
        UUID retryJobId = jobRepo.addPendingEnrichment(retryPlaceId);

        PlaceId noMatchPlaceId = insertApproxPlace(store, "No Match Spot");
        UUID noMatchJobId = jobRepo.addPendingEnrichment(noMatchPlaceId);

        UUID unanchoredJobId = UUID.randomUUID();
        jobRepo.addPendingLookup(
                new PendingCoordinateJob(
                        unanchoredJobId,
                        UUID.randomUUID(),
                        ImportRecordKind.SAVED_CSV,
                        "Colosseum",
                        null,
                        null,
                        null,
                        "{\"listName\":\"Want to go\"}"));

        UUID placeholderJobId = UUID.randomUUID();
        jobRepo.addPendingLookup(
                new PendingCoordinateJob(
                        placeholderJobId,
                        UUID.randomUUID(),
                        ImportRecordKind.SAVED_CSV,
                        "Dropped Pin",
                        null,
                        null,
                        null,
                        "{\"listName\":\"Want to go\"}"));

        catalogPort.anchoredOutcomes.put(matchPlaceId, wawelMatch());
        catalogPort.anchoredOutcomes.put(
                retryPlaceId,
                new OpenPoiCatalogPort.EnrichmentLookupOutcome.TransientFailure("Overpass 429"));
        catalogPort.anchoredOutcomes.put(
                noMatchPlaceId,
                new OpenPoiCatalogPort.EnrichmentLookupOutcome.NoMatch("Not found"));
        catalogPort.unanchoredOutcomes.put(
                unanchoredJobId,
                new OpenPoiCatalogPort.EnrichmentLookupOutcome.Matched(
                        new OpenPoiCatalogPort.OpenPoiMatch(
                                new OpenPoiCatalogPort.OpenPoiCandidate(
                                        "way/202",
                                        "Colosseum",
                                        new GeoPoint(41.8902, 12.4922),
                                        Map.of("historic", "monument"),
                                        "Rome",
                                        "IT",
                                        null),
                                0.96,
                                0.0,
                                PlaceCategory.LANDMARK,
                                "monument",
                                "Rome",
                                null,
                                null)));

        RunEnrichmentBatch runner =
                createRunner(properties(true, 2, 2), store, jobRepo, catalogPort);

        EnrichmentBatchResultView live = runner.runBatch(10, false);
        assertThat(live.dryRun()).isFalse();
        assertThat(live.claimedCount()).isEqualTo(5);
        assertThat(live.matchedCount()).isEqualTo(2);
        assertThat(live.upgradedCoordsCount()).isEqualTo(2);
        assertThat(live.upgradedCategoryCount()).isEqualTo(2);
        assertThat(live.photosAddedCount()).isEqualTo(1);
        assertThat(live.failedCount()).isEqualTo(1);
        assertThat(live.skippedCount()).isEqualTo(2);
        assertThat(live.remainingPendingCount()).isEqualTo(1);

        assertThat(jobRepo.statusOf(matchJobId)).isEqualTo("COMPLETED");
        assertThat(jobRepo.statusOf(retryJobId)).isEqualTo("FAILED");
        assertThat(jobRepo.statusOf(noMatchJobId)).isEqualTo("SKIPPED");
        assertThat(jobRepo.statusOf(unanchoredJobId)).isEqualTo("COMPLETED");
        assertThat(jobRepo.statusOf(placeholderJobId)).isEqualTo("SKIPPED");
        assertThat(store.place(matchPlaceId).coordSource).isEqualTo(CoordSource.OPEN_CATALOG);
        assertThat(store.place(matchPlaceId).openingHoursJson)
                .isEqualTo("{\"raw\":\"Mo-Su 09:00-17:00\"}");
        assertThat(store.placeCount()).isEqualTo(4);
    }

    @Test
    void marksExhaustedTransportFailuresAsRetryableSkips() {
        SteppingClock clock = new SteppingClock();
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();
        PlaceId placeId = insertApproxPlace(store, "Throttled Spot");
        UUID jobId = jobRepo.addPendingEnrichment(placeId);
        catalogPort.anchoredOutcomes.put(
                placeId,
                new OpenPoiCatalogPort.EnrichmentLookupOutcome.TransientFailure("overpass: 503"));
        RunEnrichmentBatch runner =
                createRunner(properties(true, 2, 1), store, jobRepo, catalogPort, clock);

        runner.runBatch(5, false);

        assertThat(jobRepo.statusOf(jobId)).isEqualTo("SKIPPED");
        assertThat(jobRepo.outcomeOf(jobId)).isEqualTo("TRANSPORT_FAILURE");
    }

    @Test
    void marksUnmatchedPlacesWithANoMatchOutcome() {
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository();
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();
        PlaceId placeId = insertApproxPlace(store, "Nowhere Spot");
        UUID jobId = jobRepo.addPendingEnrichment(placeId);
        RunEnrichmentBatch runner =
                createRunner(properties(true, 2, 2), store, jobRepo, catalogPort);

        runner.runBatch(5, false);

        assertThat(jobRepo.statusOf(jobId)).isEqualTo("SKIPPED");
        assertThat(jobRepo.outcomeOf(jobId)).isEqualTo("NO_MATCH");
    }

    @Test
    void enforcesSingleFlightGuardAndDrainsBackgroundAcrossMultipleBatches()
            throws InterruptedException {
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository();
        CountDownLatch enteredPort = new CountDownLatch(1);
        CountDownLatch releasePort = new CountDownLatch(1);

        PlaceId firstId = insertApproxPlace(store, "First Spot");
        PlaceId secondId = insertApproxPlace(store, "Second Spot");
        PlaceId thirdId = insertApproxPlace(store, "Third Spot");
        UUID firstJob = jobRepo.addPendingEnrichment(firstId);
        UUID secondJob = jobRepo.addPendingEnrichment(secondId);
        UUID thirdJob = jobRepo.addPendingEnrichment(thirdId);

        OpenPoiCatalogPort blockingPort =
                new OpenPoiCatalogPort() {
                    @Override
                    public Map<PlaceId, EnrichmentLookupOutcome> enrichAnchoredBatch(
                            List<PlaceEnrichmentTargetView> targets) {
                        enteredPort.countDown();
                        try {
                            releasePort.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                        }
                        return targets.stream()
                                .collect(
                                        java.util.stream.Collectors.toUnmodifiableMap(
                                                PlaceEnrichmentTargetView::placeId,
                                                t ->
                                                        new EnrichmentLookupOutcome.NoMatch(
                                                                "done " + t.canonicalName())));
                    }

                    @Override
                    public EnrichmentLookupOutcome resolveUnanchored(
                            UnanchoredLookupTarget target) {
                        return new EnrichmentLookupOutcome.NoMatch("none");
                    }
                };

        RunEnrichmentBatch runner =
                createRunner(properties(true, 2, 1), store, jobRepo, blockingPort);

        EnrichmentBatchResultView started = runner.startDrain(10, false);
        assertThat(started.startedInBackground()).isTrue();
        assertThat(started.alreadyRunning()).isFalse();
        assertThat(enteredPort.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(runner.isRunning()).isTrue();

        EnrichmentBatchResultView concurrent = runner.runBatch(10, false);
        assertThat(concurrent.alreadyRunning()).isTrue();
        assertThat(concurrent.startedInBackground()).isFalse();

        releasePort.countDown();
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (runner.isRunning() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }

        assertThat(runner.isRunning()).isFalse();
        assertThat(jobRepo.statusOf(firstJob)).isEqualTo("SKIPPED");
        assertThat(jobRepo.statusOf(secondJob)).isEqualTo("SKIPPED");
        assertThat(jobRepo.statusOf(thirdJob)).isEqualTo("SKIPPED");
        runner.onShutdown();
    }

    @Test
    void failsClaimedJobsWithoutRefundingAttemptsAndClearsRunningFlagWhenCatalogPortThrows() {
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository();
        PlaceId placeId = insertApproxPlace(store, "Boom Spot");
        UUID jobId = jobRepo.addPendingEnrichment(placeId);

        RunEnrichmentBatch runner =
                createRunner(properties(true, 2, 2), store, jobRepo, crashingPort());

        assertThatThrownBy(() -> runner.runBatch(5, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unexpected catalog crash");
        assertThat(runner.isRunning()).isFalse();
        assertThat(jobRepo.statusOf(jobId)).isEqualTo("FAILED");
        assertThat(jobRepo.attemptsOf(jobId)).isEqualTo(1);
        assertThat(jobRepo.lastErrorOf(jobId)).contains("unexpected catalog crash");
    }

    @Test
    void skipsPoisonJobOnceRetriesAreExhausted() {
        SteppingClock clock = new SteppingClock();
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository(clock);
        UUID jobId = jobRepo.addPendingEnrichment(insertApproxPlace(store, "Poison Spot"));
        RunEnrichmentBatch runner =
                createRunner(properties(true, 2, 2), store, jobRepo, crashingPort(), clock);

        assertThatThrownBy(() -> runner.runBatch(5, false))
                .isInstanceOf(IllegalStateException.class);
        assertThat(jobRepo.statusOf(jobId)).isEqualTo("FAILED");
        assertThat(runner.runBatch(5, false).claimedCount()).isZero();

        clock.advance(Duration.ofMinutes(1));
        assertThatThrownBy(() -> runner.runBatch(5, false))
                .isInstanceOf(IllegalStateException.class);
        assertThat(jobRepo.statusOf(jobId)).isEqualTo("SKIPPED");
        assertThat(jobRepo.attemptsOf(jobId)).isEqualTo(2);
    }

    @Test
    void failsClaimedJobsWhenThePersistTransactionThrows() {
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository();
        FakeOpenPoiCatalogPort catalogPort = new FakeOpenPoiCatalogPort();
        PlaceId placeId = insertApproxPlace(store, "Wawel Royal Castle");
        UUID jobId = jobRepo.addPendingEnrichment(placeId);
        catalogPort.anchoredOutcomes.put(placeId, wawelMatch());
        jobRepo.failCompletions();
        RunEnrichmentBatch runner =
                createRunner(properties(true, 2, 2), store, jobRepo, catalogPort);

        assertThatThrownBy(() -> runner.runBatch(5, false)).hasMessage("persist failed");
        assertThat(runner.isRunning()).isFalse();
        assertThat(jobRepo.statusOf(jobId)).isEqualTo("FAILED");
        assertThat(jobRepo.attemptsOf(jobId)).isEqualTo(1);
    }

    private static OpenPoiCatalogPort crashingPort() {
        return new OpenPoiCatalogPort() {
            @Override
            public Map<PlaceId, EnrichmentLookupOutcome> enrichAnchoredBatch(
                    List<PlaceEnrichmentTargetView> targets) {
                throw new IllegalStateException("unexpected catalog crash");
            }

            @Override
            public EnrichmentLookupOutcome resolveUnanchored(UnanchoredLookupTarget target) {
                return new EnrichmentLookupOutcome.NoMatch("unused");
            }
        };
    }
}
