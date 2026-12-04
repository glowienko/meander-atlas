package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.atlas.domain.FilterValues;
import com.meanderatlas.atlas.domain.RegionCodeNormalizer;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.VisitStatus;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record PlaceQueryFilter(
        @Nullable String q,
        @Nullable VisitStatus visitStatus,
        @Nullable DerivedRole derivedRole,
        List<PlaceCategory> categories,
        @Nullable String account,
        List<String> lists,
        @Nullable String countryCode,
        @Nullable UUID admin1Id,
        @Nullable BoundingBox bbox) {

    public PlaceQueryFilter {
        q = RegionCodeNormalizer.trimToNull(q);
        account = RegionCodeNormalizer.trimToNull(account);
        categories = FilterValues.normalizeCategories(categories);
        lists = FilterValues.normalizeLists(lists);
        countryCode = RegionCodeNormalizer.normalizeCountryCode(countryCode);
    }

    public static PlaceQueryFilter forCountry(String countryCode) {
        return new PlaceQueryFilter(
                null, null, null, List.of(), null, List.of(), countryCode, null, null);
    }

    public static PlaceQueryFilter forAdmin1(UUID admin1Id) {
        return new PlaceQueryFilter(
                null, null, null, List.of(), null, List.of(), null, admin1Id, null);
    }
}
