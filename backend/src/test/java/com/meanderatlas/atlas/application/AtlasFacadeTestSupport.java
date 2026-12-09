package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.AtlasFacade;
import com.meanderatlas.shared.CurrentUserProvider;

public final class AtlasFacadeTestSupport {

    private AtlasFacadeTestSupport() {}

    public static AtlasFacade create(InMemoryAtlasStore store, CurrentUserProvider userProvider) {
        return new AtlasFacade(
                new QueryAtlasPlaces(new FakePlaceRepository(store), userProvider),
                new ImportAtlasPlace(
                        new FakePlaceImportRepository(store),
                        new FakePlaceMembershipRepository(store),
                        new FakePlaceVisitStateRepository(store),
                        userProvider),
                new ReconcileTimelineVisit(
                        new FakeTimelineMatchRepository(store),
                        new FakePlaceVisitStateRepository(store),
                        userProvider),
                new ManagePlaceEnrichment(
                        new FakePlaceEnrichmentRepository(store),
                        new FakePlaceMembershipRepository(store),
                        userProvider));
    }
}
