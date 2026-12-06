package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import org.jspecify.annotations.Nullable;

public record HeuristicCategoryUpdate(
        PlaceId placeId, PlaceCategory category, @Nullable String subcategory) {}
