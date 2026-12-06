package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.GeoPoint;
import org.jspecify.annotations.Nullable;

public record CanonicalPlaceMatchQuery(
        @Nullable String googlePlaceId,
        @Nullable Long googleCid,
        GeoPoint coordinates,
        String canonicalName,
        double radiusMeters,
        double minTrigramSimilarity) {}
