package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import org.jspecify.annotations.Nullable;

public interface PlaceEnrichmentRepository {

    List<PlaceId> findPlaceIdsNeedingEnrichment(UserId userId, @Nullable List<PlaceId> within);

    List<PlaceEnrichmentTarget> findEnrichmentTargets(UserId userId, List<PlaceId> placeIds);

    void applyPlaceEnrichment(UserId userId, PlaceEnrichmentUpdate update);

    int updateHeuristicCategories(UserId userId, List<HeuristicCategoryUpdate> updates);
}
