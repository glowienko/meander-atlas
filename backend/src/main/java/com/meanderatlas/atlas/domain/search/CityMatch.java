package com.meanderatlas.atlas.domain.search;

import com.meanderatlas.shared.GeoPoint;
import java.util.Objects;

public record CityMatch(
        long geonameId,
        String name,
        String countryCode,
        GeoPoint location,
        int population,
        boolean prefixMatch,
        double score)
        implements MatchScoring {

    public CityMatch {
        if (geonameId <= 0) {
            throw new IllegalArgumentException("geonameId must be positive: " + geonameId);
        }
        if (Objects.requireNonNull(name, "name must not be null").isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (Objects.requireNonNull(countryCode, "countryCode must not be null").isBlank()) {
            throw new IllegalArgumentException("countryCode must not be blank");
        }
        Objects.requireNonNull(location, "location must not be null");
    }
}
