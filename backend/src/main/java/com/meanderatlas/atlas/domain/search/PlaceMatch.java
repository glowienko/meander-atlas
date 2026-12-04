package com.meanderatlas.atlas.domain.search;

import com.meanderatlas.shared.GeoPoint;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record PlaceMatch(
        UUID id,
        String label,
        @Nullable String sublabel,
        GeoPoint location,
        boolean prefixMatch,
        double score)
        implements MatchScoring {

    public PlaceMatch {
        Objects.requireNonNull(id, "id must not be null");
        if (Objects.requireNonNull(label, "label must not be null").isBlank()) {
            throw new IllegalArgumentException("label must not be blank");
        }
        Objects.requireNonNull(location, "location must not be null");
    }
}
