package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.Collection;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface PlaceRepository {

    List<StoredPlace> findPlaces(UserId userId, PlaceQueryFilter filter);

    boolean existsPlaceForUser(UserId userId, PlaceId placeId);

    Set<PlaceId> findOwnedPlaceIds(UserId userId, List<PlaceId> placeIds);

    default void requireOwned(UserId userId, PlaceId placeId) {
        if (!existsPlaceForUser(userId, placeId)) {
            throw new NoSuchElementException("Place not found: " + placeId.value());
        }
    }

    default void requireAllOwned(UserId userId, Collection<PlaceId> placeIds) {
        Set<PlaceId> distinctIds = Set.copyOf(placeIds);
        if (distinctIds.isEmpty()) {
            return;
        }
        Set<PlaceId> ownedIds = findOwnedPlaceIds(userId, List.copyOf(distinctIds));
        if (ownedIds.size() != distinctIds.size()) {
            throw new NoSuchElementException("One or more places were not found");
        }
    }

    void updateManualCategory(
            UserId userId, PlaceId placeId, PlaceCategory category, @Nullable String subcategory);

    void updatePersonalNote(UserId userId, PlaceId placeId, @Nullable String personalNote);

    boolean deletePlace(UserId userId, PlaceId placeId);

    int deletePlaces(UserId userId, List<PlaceId> placeIds);
}
