package com.meanderatlas.atlas;

import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record AttachCsvMembershipCommand(
        long googleCid,
        String canonicalName,
        @Nullable GeoPoint exactCoordinates,
        PlaceCategory category,
        @Nullable String subcategory,
        CategorySource categorySource,
        ImportedMembership membership,
        @Nullable InitialVisit initialVisit) {

    public AttachCsvMembershipCommand {
        Objects.requireNonNull(canonicalName, "canonicalName must not be null");
        Objects.requireNonNull(category, "category must not be null");
        Objects.requireNonNull(categorySource, "categorySource must not be null");
        Objects.requireNonNull(membership, "membership must not be null");
    }
}
