package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.PlaceCategory;
import org.jspecify.annotations.Nullable;

public record PlaceClassificationData(
        PlaceCategory category, @Nullable String subcategory, CategorySource categorySource) {}
