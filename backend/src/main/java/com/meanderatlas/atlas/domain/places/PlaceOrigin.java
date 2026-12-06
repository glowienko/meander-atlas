package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.GeoPoint;
import org.jspecify.annotations.Nullable;

public record PlaceOrigin(
        GeoPoint coordinates,
        CoordSource coordSource,
        @Nullable String fallbackCountryCode,
        @Nullable String cityName) {}
