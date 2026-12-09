package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.AtlasPlaceFilterQuery;
import com.meanderatlas.atlas.AtlasPlaceView;
import com.meanderatlas.atlas.PlaceMembershipView;
import com.meanderatlas.atlas.domain.places.BoundingBox;
import com.meanderatlas.atlas.domain.places.PlaceQueryFilter;
import com.meanderatlas.atlas.domain.places.StoredMembership;
import com.meanderatlas.atlas.domain.places.StoredPlace;
import java.util.List;
import org.jspecify.annotations.Nullable;

final class AtlasViewMapper {

    private AtlasViewMapper() {}

    static PlaceQueryFilter toPlaceQueryFilter(AtlasPlaceFilterQuery query) {
        BoundingBox bbox =
                toBoundingBox(query.minLng(), query.minLat(), query.maxLng(), query.maxLat());
        return new PlaceQueryFilter(
                query.q(),
                query.visitStatus(),
                query.derivedRole(),
                query.categories(),
                query.lists(),
                query.countryCode(),
                query.admin1Id(),
                bbox);
    }

    static AtlasPlaceView toPlaceView(StoredPlace place) {
        List<PlaceMembershipView> memberships =
                place.memberships().stream().map(AtlasViewMapper::toMembershipView).toList();
        return new AtlasPlaceView(
                place.id().value(),
                place.canonicalName(),
                place.coordinates().latitude(),
                place.coordinates().longitude(),
                place.category(),
                place.subcategory(),
                place.categorySource(),
                place.derivedRole(),
                place.visitStatus(),
                place.visitSource(),
                place.visitCount(),
                place.firstVisitedAt(),
                place.lastVisitedAt(),
                place.countryCode(),
                place.admin1Id(),
                place.admin1Code(),
                place.admin1Name(),
                place.cityName(),
                place.coordSource(),
                place.photoUrl(),
                place.personalNote(),
                memberships);
    }

    static PlaceMembershipView toMembershipView(StoredMembership membership) {
        return new PlaceMembershipView(
                membership.listName(),
                membership.listKind(),
                membership.note(),
                membership.tags(),
                membership.sourceUrl(),
                membership.savedAt());
    }

    private static @Nullable BoundingBox toBoundingBox(
            @Nullable Double minLng,
            @Nullable Double minLat,
            @Nullable Double maxLng,
            @Nullable Double maxLat) {
        if (minLng == null && minLat == null && maxLng == null && maxLat == null) {
            return null;
        }
        if (minLng == null || minLat == null || maxLng == null || maxLat == null) {
            throw new IllegalArgumentException(
                    "All four bounding box parameters (minLng, minLat, maxLng, maxLat) are required together");
        }
        return new BoundingBox(minLng, minLat, maxLng, maxLat);
    }
}
