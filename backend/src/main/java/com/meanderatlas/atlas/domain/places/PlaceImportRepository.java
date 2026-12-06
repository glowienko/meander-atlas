package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.Optional;

public interface PlaceImportRepository {

    Optional<MatchedPlace> findCanonicalMatch(UserId userId, CanonicalPlaceMatchQuery query);

    Optional<MatchedPlace> findByGoogleCid(UserId userId, long googleCid);

    PlaceId insertImportedPlace(UserId userId, ImportedPlaceInsert insert);

    void updatePlaceAfterMerge(UserId userId, PlaceMergeUpdate update);
}
