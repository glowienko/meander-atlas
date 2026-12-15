package com.meanderatlas.ingestion.application;

import com.meanderatlas.atlas.AtlasFacade;
import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.atlas.application.AtlasFacadeTestSupport;
import com.meanderatlas.atlas.application.FakePlaceImportRepository;
import com.meanderatlas.atlas.application.InMemoryAtlasStore;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.transaction.support.TransactionOperations;

abstract class RunEnrichmentBatchTestSupport {

    protected static final UserId USER_ID =
            new UserId(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    protected static OpenPoiCatalogPort.EnrichmentLookupOutcome wawelMatch() {
        return new OpenPoiCatalogPort.EnrichmentLookupOutcome.Matched(
                new OpenPoiCatalogPort.OpenPoiMatch(
                        new OpenPoiCatalogPort.OpenPoiCandidate(
                                "way/101",
                                "Wawel Royal Castle",
                                new GeoPoint(50.0541, 19.9355),
                                Map.of("historic", "castle"),
                                "Kraków",
                                "PL",
                                "Mo-Su 09:00-17:00"),
                        0.98,
                        15.0,
                        PlaceCategory.LANDMARK,
                        "castle",
                        "Kraków",
                        "https://upload.wikimedia.org/wikipedia/commons/wawel.jpg",
                        "Mo-Su 09:00-17:00"));
    }

    protected static PlaceId insertApproxPlace(InMemoryAtlasStore store, String name) {
        return new FakePlaceImportRepository(store)
                .insertImportedPlace(
                        USER_ID,
                        name,
                        new GeoPoint(50.0540, 19.9354),
                        CoordSource.TAKEOUT_S2_APPROX,
                        null,
                        null,
                        PlaceCategory.UNCATEGORIZED,
                        null,
                        CategorySource.HEURISTIC,
                        DerivedRole.BACKLOG,
                        "PL",
                        null);
    }

    protected static RunEnrichmentBatch createRunner(
            EnrichmentProperties properties,
            InMemoryAtlasStore store,
            FakeEnrichmentJobRepository jobRepo,
            OpenPoiCatalogPort catalogPort) {
        return createRunner(properties, store, jobRepo, catalogPort, Clock.systemUTC());
    }

    protected static RunEnrichmentBatch createRunner(
            EnrichmentProperties properties,
            InMemoryAtlasStore store,
            FakeEnrichmentJobRepository jobRepo,
            OpenPoiCatalogPort catalogPort,
            Clock clock) {
        CurrentUserProvider userProvider = () -> USER_ID;
        AtlasFacade atlasFacade = AtlasFacadeTestSupport.create(store, userProvider);
        return new RunEnrichmentBatch(
                properties,
                jobRepo,
                catalogPort,
                atlasFacade,
                userProvider,
                TransactionOperations.withoutTransaction(),
                new SimpleAsyncTaskExecutor("enrichment-test-"),
                clock);
    }

    protected static final class FakeOpenPoiCatalogPort implements OpenPoiCatalogPort {
        final Map<PlaceId, EnrichmentLookupOutcome> anchoredOutcomes = new HashMap<>();
        final Map<UUID, EnrichmentLookupOutcome> unanchoredOutcomes = new HashMap<>();

        @Override
        public Map<PlaceId, EnrichmentLookupOutcome> enrichAnchoredBatch(
                List<PlaceEnrichmentTargetView> targets) {
            return targets.stream()
                    .collect(
                            java.util.stream.Collectors.toUnmodifiableMap(
                                    PlaceEnrichmentTargetView::placeId,
                                    target ->
                                            anchoredOutcomes.getOrDefault(
                                                    target.placeId(),
                                                    new EnrichmentLookupOutcome.NoMatch("miss"))));
        }

        @Override
        public EnrichmentLookupOutcome resolveUnanchored(UnanchoredLookupTarget target) {
            return unanchoredOutcomes.getOrDefault(
                    target.jobId(), new EnrichmentLookupOutcome.NoMatch("miss"));
        }
    }
}
