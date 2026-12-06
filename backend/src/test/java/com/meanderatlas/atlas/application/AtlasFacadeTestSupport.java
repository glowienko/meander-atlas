package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.AtlasFacade;
import com.meanderatlas.atlas.domain.RegionLevel;
import com.meanderatlas.atlas.domain.boundaries.RegionBoundaryRepository;
import com.meanderatlas.atlas.domain.cities.City;
import com.meanderatlas.atlas.domain.cities.CityRepository;
import com.meanderatlas.atlas.domain.places.AtlasPlaceRepository;
import com.meanderatlas.atlas.domain.search.CityMatch;
import com.meanderatlas.atlas.domain.search.PlaceMatch;
import com.meanderatlas.atlas.domain.search.RegionMatch;
import com.meanderatlas.atlas.domain.search.UnifiedSearchRepository;
import com.meanderatlas.atlas.domain.stats.AtlasStatsRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.UserId;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import org.springframework.transaction.support.TransactionOperations;

public final class AtlasFacadeTestSupport {

    private AtlasFacadeTestSupport() {}

    public static AtlasFacade create(
            AtlasPlaceRepository placeRepo,
            RegionBoundaryRepository boundaryRepo,
            AtlasStatsRepository statsRepo,
            Path boundariesDir,
            CurrentUserProvider userProvider) {
        ImportedPlaceMerger merger = new ImportedPlaceMerger(placeRepo);
        return new AtlasFacade(
                new GetAtlasHealth(() -> "3.5.3"),
                new SeedRegionBoundaries(
                        boundaryRepo,
                        boundariesDir.toString(),
                        TransactionOperations.withoutTransaction()),
                new SeedCities(
                        new NoOpCityRepository(),
                        boundariesDir.resolve("geonames-cities15000.tsv").toString(),
                        TransactionOperations.withoutTransaction()),
                new SearchAtlas(new NoOpSearchRepository(), userProvider),
                new GetRegionMvtTile(boundaryRepo),
                new QueryAtlasPlaces(placeRepo, userProvider),
                new GetRegionSummaries(statsRepo, userProvider),
                new GetRegionDossier(statsRepo, placeRepo, userProvider),
                new GetAtlasStats(statsRepo, userProvider),
                new UpdatePlaceVisitStatus(placeRepo, userProvider, Clock.systemUTC()),
                new UpdatePlaceCategory(placeRepo, userProvider),
                new UpdatePlaceNote(placeRepo, userProvider),
                new UpdatePlaceLists(placeRepo, (userId, preference) -> {}, userProvider),
                new BulkAssignPlacesToList(placeRepo, (userId, preference) -> {}, userProvider),
                new BulkUpdatePlaceVisitStatus(placeRepo, userProvider, Clock.systemUTC()),
                new RestorePlaceVisitStates(placeRepo, userProvider),
                new UpsertImportedPlace(placeRepo, userProvider, merger),
                new AttachCsvMembershipByCid(placeRepo, userProvider, merger),
                new ReconcileTimelineVisit(placeRepo, userProvider),
                new FindPlacesNeedingEnrichment(placeRepo, userProvider),
                new FindPlaceEnrichmentTargets(placeRepo, userProvider),
                new ApplyPlaceEnrichment(placeRepo, userProvider),
                new ApplyHeuristicCategories(placeRepo, userProvider),
                new UpdateListPreference((userId, preference) -> {}, userProvider),
                new DeletePlace(placeRepo, userProvider),
                new MergeList(placeRepo, (userId, preference) -> {}, userProvider),
                new DeleteList(placeRepo, (userId, preference) -> {}, userProvider));
    }

    private static final class NoOpSearchRepository implements UnifiedSearchRepository {

        @Override
        public List<PlaceMatch> searchPlaces(UserId userId, String query, int maxResults) {
            return List.of();
        }

        @Override
        public List<CityMatch> searchCities(String query, int maxResults) {
            return List.of();
        }

        @Override
        public List<RegionMatch> searchRegions(RegionLevel level, String query, int maxResults) {
            return List.of();
        }
    }

    private static final class NoOpCityRepository implements CityRepository {

        @Override
        public long count() {
            return 0;
        }

        @Override
        public int insertAll(List<City> cities) {
            return 0;
        }
    }
}
