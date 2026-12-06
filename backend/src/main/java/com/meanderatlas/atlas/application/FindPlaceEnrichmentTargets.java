package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceId;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FindPlaceEnrichmentTargets {

    private final PlaceEnrichmentRepository enrichmentRepository;
    private final CurrentUserProvider currentUserProvider;

    public FindPlaceEnrichmentTargets(
            PlaceEnrichmentRepository enrichmentRepository,
            CurrentUserProvider currentUserProvider) {
        this.enrichmentRepository = enrichmentRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional(readOnly = true)
    public List<PlaceId> findIdsNeedingEnrichment(@Nullable List<PlaceId> within) {
        return enrichmentRepository.findPlaceIdsNeedingEnrichment(
                currentUserProvider.currentUserId(), within);
    }

    @Transactional(readOnly = true)
    public List<PlaceEnrichmentTargetView> execute(List<PlaceId> placeIds) {
        if (placeIds.isEmpty()) {
            return List.of();
        }
        return enrichmentRepository
                .findEnrichmentTargets(currentUserProvider.currentUserId(), placeIds)
                .stream()
                .map(target ->
                        new PlaceEnrichmentTargetView(
                                target.placeId(),
                                target.canonicalName(),
                                target.coordinates().latitude(),
                                target.coordinates().longitude(),
                                target.coordSource(),
                                target.category(),
                                target.categorySource(),
                                target.osmId(),
                                target.photoUrl(),
                                target.countryCode(),
                                target.cityName()))
                .toList();
    }
}
