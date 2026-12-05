package com.meanderatlas.atlas.domain.cities;

import com.meanderatlas.shared.GeoPoint;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record City(
        long geonameId,
        String name,
        String asciiname,
        String countryCode,
        @Nullable String admin1Code,
        GeoPoint location,
        int population) {

    public City {
        if (geonameId <= 0) {
            throw new IllegalArgumentException("geonameId must be positive: " + geonameId);
        }
        if (isBlank(name)) {
            throw new IllegalArgumentException("city name must not be blank");
        }
        if (isBlank(asciiname)) {
            throw new IllegalArgumentException("city asciiname must not be blank");
        }
        if (isBlank(countryCode)) {
            throw new IllegalArgumentException("countryCode must not be blank");
        }
        if (population < 0) {
            throw new IllegalArgumentException("population must not be negative: " + population);
        }
        Objects.requireNonNull(location, "location must not be null");
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
