package com.meanderatlas.atlas.domain;

import com.meanderatlas.shared.PlaceCategory;
import java.util.List;
import java.util.Objects;

public final class FilterValues {

    private FilterValues() {}

    public static List<PlaceCategory> normalizeCategories(List<PlaceCategory> categories) {
        return categories.stream().filter(Objects::nonNull).distinct().sorted().toList();
    }

    public static List<String> normalizeLists(List<String> lists) {
        return lists.stream()
                .map(RegionCodeNormalizer::trimToNull)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
    }
}
