package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.AtlasFacade;
import com.meanderatlas.shared.CurrentUserProvider;

public final class AtlasFacadeTestSupport {

    private AtlasFacadeTestSupport() {}

    public static AtlasFacade create(
            FakeAtlasPlaceRepository placeRepo, CurrentUserProvider userProvider) {
        ImportedPlaceMerger merger = new ImportedPlaceMerger(placeRepo, placeRepo, placeRepo);
        return new AtlasFacade(
                new QueryAtlasPlaces(placeRepo, userProvider),
                new UpsertImportedPlace(placeRepo, placeRepo, userProvider, merger),
                new AttachCsvMembershipByCid(placeRepo, userProvider, merger),
                new ReconcileTimelineVisit(placeRepo, placeRepo, userProvider),
                new FindPlaceEnrichmentTargets(placeRepo, userProvider),
                new ApplyPlaceEnrichment(placeRepo, placeRepo, userProvider),
                new ApplyHeuristicCategories(placeRepo, userProvider));
    }
}
