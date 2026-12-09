package com.meanderatlas.ingestion.application;

import static com.meanderatlas.ingestion.OpenCatalogTestData.properties;
import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.atlas.AtlasFacade;
import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.atlas.application.AtlasFacadeTestSupport;
import com.meanderatlas.atlas.application.FakeAtlasPlaceRepository;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort;
import com.meanderatlas.ingestion.domain.source.EnrichmentJobRepository.PendingCoordinateJob;
import com.meanderatlas.ingestion.domain.source.ImportRecordKind;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class RunStartupIngestionSweepTest {

    private static final UserId USER_ID =
            new UserId(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void materializesLegacyPendingCoordinateJobsAndResumesBackgroundEnrichmentWhenEnabled() {
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository();
        AtomicInteger backgroundLaunches = new AtomicInteger();

        UUID legacyJobId = UUID.randomUUID();
        jobRepo.addPendingLookup(
                new PendingCoordinateJob(
                        legacyJobId,
                        UUID.randomUUID(),
                        ImportRecordKind.SAVED_CSV,
                        "Wawel Legacy S2",
                        "https://www.google.com/maps/place/Wawel/data=!4m2!3m1!1s0x47165b120455da67:0x999004",
                        null,
                        null,
                        "{\"listName\":\"Want to go\"}"));

        RunStartupIngestionSweep sweep = createSweep(placeRepo, jobRepo, true, backgroundLaunches);

        sweep.execute();

        assertThat(jobRepo.countPendingCoordinateLookups(USER_ID)).isZero();
        assertThat(jobRepo.enqueuedEnrichmentPlaceIds()).hasSize(1);
        assertThat(backgroundLaunches.get()).isEqualTo(1);
    }

    @Test
    void skipsMaterializationAndBackgroundDrainWhenEmptyOrDisabled() {
        FakeAtlasPlaceRepository placeRepo = new FakeAtlasPlaceRepository();
        FakeEnrichmentJobRepository jobRepo = new FakeEnrichmentJobRepository();
        AtomicInteger backgroundLaunches = new AtomicInteger();

        RunStartupIngestionSweep sweep = createSweep(placeRepo, jobRepo, false, backgroundLaunches);
        sweep.execute();
        assertThat(backgroundLaunches.get()).isZero();

        UUID legacyJobId = UUID.randomUUID();
        jobRepo.addPendingLookup(
                new PendingCoordinateJob(
                        legacyJobId,
                        UUID.randomUUID(),
                        ImportRecordKind.SAVED_CSV,
                        "47°55'12.3\"N 106°54'19.8\"E",
                        null,
                        null,
                        null,
                        "{\"listName\":\"Want to go\"}"));

        sweep.execute();
        assertThat(jobRepo.countPendingCoordinateLookups(USER_ID)).isZero();
        assertThat(backgroundLaunches.get()).isZero();
    }

    private static RunStartupIngestionSweep createSweep(
            FakeAtlasPlaceRepository placeRepo,
            FakeEnrichmentJobRepository jobRepo,
            boolean enrichmentEnabled,
            AtomicInteger backgroundLaunches) {
        CurrentUserProvider userProvider = () -> USER_ID;
        AtlasFacade atlasFacade = AtlasFacadeTestSupport.create(placeRepo, userProvider);
        MaterializePendingCoordinateJobs materialize =
                new MaterializePendingCoordinateJobs(
                        jobRepo,
                        atlasFacade,
                        userProvider,
                        TransactionOperations.withoutTransaction(),
                        new ImportedPlaceResolver(atlasFacade));
        RunEnrichmentBatch runEnrichmentBatch =
                new RunEnrichmentBatch(
                        properties(enrichmentEnabled, 10, 2),
                        jobRepo,
                        new NoOpCatalogPort(),
                        atlasFacade,
                        userProvider,
                        TransactionOperations.withoutTransaction(),
                        task -> {
                            backgroundLaunches.incrementAndGet();
                            task.run();
                        },
                        Clock.fixed(Instant.parse("2026-11-27T12:00:00Z"), ZoneOffset.UTC));
        return new RunStartupIngestionSweep(
                jobRepo,
                materialize,
                new BackfillHeuristicCategories(atlasFacade),
                runEnrichmentBatch,
                userProvider,
                true);
    }

    private static final class NoOpCatalogPort implements OpenPoiCatalogPort {
        @Override
        public Map<PlaceId, EnrichmentLookupOutcome> enrichAnchoredBatch(
                List<PlaceEnrichmentTargetView> targets) {
            return Map.of();
        }

        @Override
        public EnrichmentLookupOutcome resolveUnanchored(UnanchoredLookupTarget target) {
            return new EnrichmentLookupOutcome.NoMatch("noop");
        }
    }
}
