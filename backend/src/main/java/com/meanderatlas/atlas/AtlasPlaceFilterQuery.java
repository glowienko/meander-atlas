package com.meanderatlas.atlas;

import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.VisitStatus;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record AtlasPlaceFilterQuery(
        @Nullable String q,
        @Nullable VisitStatus visitStatus,
        @Nullable DerivedRole derivedRole,
        List<PlaceCategory> categories,
        @Nullable String account,
        List<String> lists,
        @Nullable String countryCode,
        @Nullable UUID admin1Id,
        @Nullable Double minLng,
        @Nullable Double minLat,
        @Nullable Double maxLng,
        @Nullable Double maxLat) {}
