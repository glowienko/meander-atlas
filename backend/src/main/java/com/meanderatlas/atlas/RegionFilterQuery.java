package com.meanderatlas.atlas;

import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.PlaceCategory;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record RegionFilterQuery(
        @Nullable String q,
        @Nullable DerivedRole derivedRole,
        List<PlaceCategory> categories,
        @Nullable String account,
        List<String> lists) {}
