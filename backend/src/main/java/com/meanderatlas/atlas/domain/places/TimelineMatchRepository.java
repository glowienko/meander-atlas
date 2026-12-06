package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface TimelineMatchRepository {

    Optional<TimelineMatchCandidate> findTimelineMatchCandidate(
            UserId userId,
            @Nullable String googlePlaceId,
            GeoPoint coordinates,
            double exactRadiusMeters,
            double triageMaxRadiusMeters);

    void backfillGooglePlaceId(UserId userId, PlaceId placeId, String googlePlaceId);
}
