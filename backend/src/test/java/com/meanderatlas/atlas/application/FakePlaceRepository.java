package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.application.InMemoryAtlasStore.MutablePlaceRecord;
import com.meanderatlas.atlas.domain.places.PlaceQueryFilter;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.atlas.domain.places.StoredPlace;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public final class FakePlaceRepository implements PlaceRepository {

    private final InMemoryAtlasStore store;

    public FakePlaceRepository(InMemoryAtlasStore store) {
        this.store = store;
    }

    @Override
    public List<StoredPlace> findPlaces(UserId userId, PlaceQueryFilter filter) {
        return List.of();
    }

    @Override
    public boolean existsPlaceForUser(UserId userId, PlaceId placeId) {
        MutablePlaceRecord record = store.places.get(placeId);
        return record != null && record.userId.equals(userId);
    }

    @Override
    public Set<PlaceId> findOwnedPlaceIds(UserId userId, List<PlaceId> placeIds) {
        return placeIds.stream()
                .filter(id -> existsPlaceForUser(userId, id))
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public void updateManualCategory(
            UserId userId, PlaceId placeId, PlaceCategory category, @Nullable String subcategory) {
        MutablePlaceRecord record = store.places.get(placeId);
        if (record != null && record.userId.equals(userId)) {
            record.category = category;
            record.subcategory = subcategory;
            record.categorySource = CategorySource.MANUAL;
        }
    }

    @Override
    public void updatePersonalNote(UserId userId, PlaceId placeId, @Nullable String personalNote) {
        MutablePlaceRecord record = store.places.get(placeId);
        if (record != null && record.userId.equals(userId)) {
            record.personalNote = personalNote;
        }
    }

    @Override
    public boolean deletePlace(UserId userId, PlaceId placeId) {
        return false;
    }

    @Override
    public int deletePlaces(UserId userId, List<PlaceId> placeIds) {
        return 0;
    }
}
