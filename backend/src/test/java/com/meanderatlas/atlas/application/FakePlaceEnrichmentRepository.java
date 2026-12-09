package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.application.InMemoryAtlasStore.MutablePlaceRecord;
import com.meanderatlas.atlas.domain.places.HeuristicCategoryUpdate;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentRepository;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentTarget;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentUpdate;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public final class FakePlaceEnrichmentRepository implements PlaceEnrichmentRepository {

    private final InMemoryAtlasStore store;

    public FakePlaceEnrichmentRepository(InMemoryAtlasStore store) {
        this.store = store;
    }

    @Override
    public List<PlaceId> findPlaceIdsNeedingEnrichment(
            UserId userId, @Nullable List<PlaceId> within) {
        return store.places.values().stream()
                .filter(p -> p.userId.equals(userId))
                .filter(p -> within == null || within.contains(p.id))
                .filter(p ->
                        p.coordSource == CoordSource.TAKEOUT_S2_APPROX
                                || (p.coordSource == CoordSource.TAKEOUT
                                        && (p.categorySource == CategorySource.HEURISTIC
                                                || p.photoUrl == null
                                                || p.osmId == null)))
                .map(p -> p.id)
                .toList();
    }

    @Override
    public List<PlaceEnrichmentTarget> findEnrichmentTargets(
            UserId userId, List<PlaceId> placeIds) {
        return placeIds.stream()
                .distinct()
                .map(store.places::get)
                .filter(Objects::nonNull)
                .filter(p -> p.userId.equals(userId))
                .map(p ->
                        new PlaceEnrichmentTarget(
                                p.id,
                                p.canonicalName,
                                p.coordinates,
                                p.coordSource,
                                p.category,
                                p.categorySource,
                                p.osmId,
                                p.photoUrl,
                                p.countryCode,
                                p.cityName))
                .toList();
    }

    @Override
    public void applyPlaceEnrichment(UserId userId, PlaceEnrichmentUpdate update) {
        PlaceId placeId = update.placeId();
        String upgradedCanonicalName = update.upgradedCanonicalName();
        GeoPoint refinedCoordinates = update.upgradedCoordinates();
        String osmId = update.osmId();
        PlaceCategory category = update.upgradedCategory();
        String subcategory = update.upgradedSubcategory();
        DerivedRole derivedRole = update.derivedRole();
        String cityName = update.cityName();
        String photoUrl = update.photoUrl();
        String openingHoursJson = update.openingHoursJson();
        MutablePlaceRecord record = store.place(placeId);
        if (!record.userId.equals(userId)) {
            return;
        }
        if (upgradedCanonicalName != null) {
            record.canonicalName = upgradedCanonicalName;
        }
        if (refinedCoordinates != null && record.coordSource == CoordSource.TAKEOUT_S2_APPROX) {
            record.coordinates = refinedCoordinates;
            record.coordSource = CoordSource.OPEN_CATALOG;
        }
        if (osmId != null) {
            record.osmId = osmId;
        }
        if (category != null && record.categorySource != CategorySource.MANUAL) {
            record.category = category;
            record.subcategory = subcategory;
            record.categorySource = CategorySource.OPEN_CATALOG;
        }
        record.derivedRole = derivedRole;
        if ((record.cityName == null || record.cityName.isBlank()) && cityName != null) {
            record.cityName = cityName;
        }
        if ((record.photoUrl == null || record.photoUrl.isBlank()) && photoUrl != null) {
            record.photoUrl = photoUrl;
        }
        if (openingHoursJson != null) {
            record.openingHoursJson = openingHoursJson;
        }
    }

    @Override
    public int updateHeuristicCategories(UserId userId, List<HeuristicCategoryUpdate> updates) {
        return 0;
    }
}
