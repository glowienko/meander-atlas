package com.meanderatlas.atlas.domain.search;

import com.meanderatlas.atlas.domain.places.BoundingBox;
import com.meanderatlas.shared.GeoPoint;
import java.util.Objects;

public record RegionMatch(
        String code,
        String name,
        String sublabel,
        GeoPoint centroid,
        BoundingBox bounds,
        boolean prefixMatch,
        double score)
        implements MatchScoring {

    public RegionMatch {
        if (Objects.requireNonNull(code, "code must not be null").isBlank()) {
            throw new IllegalArgumentException("code must not be blank");
        }
        if (Objects.requireNonNull(name, "name must not be null").isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (Objects.requireNonNull(sublabel, "sublabel must not be null").isBlank()) {
            throw new IllegalArgumentException("sublabel must not be blank");
        }
        Objects.requireNonNull(centroid, "centroid must not be null");
        Objects.requireNonNull(bounds, "bounds must not be null");
    }
}
