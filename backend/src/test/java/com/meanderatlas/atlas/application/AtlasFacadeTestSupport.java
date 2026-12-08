package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.AtlasFacade;
import com.meanderatlas.shared.CurrentUserProvider;

public final class AtlasFacadeTestSupport {

    private AtlasFacadeTestSupport() {}

    public static AtlasFacade create(
            FakeAtlasPlaceRepository placeRepo, CurrentUserProvider userProvider) {
        return new AtlasFacade(
                new QueryAtlasPlaces(placeRepo, userProvider),
                new ImportAtlasPlace(placeRepo, placeRepo, placeRepo, userProvider),
                new ReconcileTimelineVisit(placeRepo, placeRepo, userProvider),
                new ManagePlaceEnrichment(placeRepo, placeRepo, userProvider));
    }
}
