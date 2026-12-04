package com.meanderatlas.atlas.domain.stats;

import com.meanderatlas.atlas.domain.FilterValues;
import com.meanderatlas.atlas.domain.RegionCodeNormalizer;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.PlaceCategory;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record RegionSummaryFilter(
        @Nullable String q,
        @Nullable DerivedRole derivedRole,
        List<PlaceCategory> categories,
        @Nullable String account,
        List<String> lists) {

    public RegionSummaryFilter {
        q = RegionCodeNormalizer.trimToNull(q);
        account = RegionCodeNormalizer.trimToNull(account);
        categories = FilterValues.normalizeCategories(categories);
        lists = FilterValues.normalizeLists(lists);
    }

    public static RegionSummaryFilter empty() {
        return new RegionSummaryFilter(null, null, List.of(), null, List.of());
    }
}
