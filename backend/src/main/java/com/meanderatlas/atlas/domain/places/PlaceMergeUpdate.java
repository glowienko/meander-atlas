package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceId;
import org.jspecify.annotations.Nullable;

public record PlaceMergeUpdate(
        PlaceId placeId,
        DerivedRole derivedRole,
        @Nullable GeoPoint upgradedCoordinates,
        @Nullable CoordSource upgradedCoordSource,
        @Nullable PlaceClassificationData upgradedClassification,
        ExternalPlaceIds backfillIds,
        @Nullable String fallbackCountryCode) {}
