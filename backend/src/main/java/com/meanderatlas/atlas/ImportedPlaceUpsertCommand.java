package com.meanderatlas.atlas;

import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record ImportedPlaceUpsertCommand(
        String canonicalName,
        GeoPoint coordinates,
        CoordSource coordSource,
        @Nullable String googlePlaceId,
        @Nullable Long googleCid,
        PlaceCategory category,
        @Nullable String subcategory,
        CategorySource categorySource,
        @Nullable String countryCode,
        @Nullable String cityName,
        ImportedMembership membership,
        @Nullable InitialVisit initialVisit) {

    public ImportedPlaceUpsertCommand {
        Objects.requireNonNull(canonicalName, "canonicalName must not be null");
        Objects.requireNonNull(coordinates, "coordinates must not be null");
        Objects.requireNonNull(coordSource, "coordSource must not be null");
        Objects.requireNonNull(category, "category must not be null");
        Objects.requireNonNull(categorySource, "categorySource must not be null");
        Objects.requireNonNull(membership, "membership must not be null");
    }
}
