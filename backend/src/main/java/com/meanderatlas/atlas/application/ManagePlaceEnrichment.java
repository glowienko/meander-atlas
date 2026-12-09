package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.HeuristicCategoryCommand;
import com.meanderatlas.atlas.PlaceEnrichmentCommand;
import com.meanderatlas.atlas.PlaceEnrichmentResultView;
import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.atlas.domain.DerivedRoleResolver;
import com.meanderatlas.atlas.domain.RegionCodeNormalizer;
import com.meanderatlas.atlas.domain.places.HeuristicCategoryUpdate;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentRepository;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentTarget;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentUpdate;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.CoordinateTextParser;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ManagePlaceEnrichment {

    private final PlaceEnrichmentRepository enrichmentRepository;
    private final PlaceMembershipRepository membershipRepository;
    private final CurrentUserProvider currentUserProvider;

    public ManagePlaceEnrichment(
            PlaceEnrichmentRepository enrichmentRepository,
            PlaceMembershipRepository membershipRepository,
            CurrentUserProvider currentUserProvider) {
        this.enrichmentRepository = enrichmentRepository;
        this.membershipRepository = membershipRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional(readOnly = true)
    public List<PlaceId> findIdsNeedingEnrichment(@Nullable List<PlaceId> within) {
        return enrichmentRepository.findPlaceIdsNeedingEnrichment(
                currentUserProvider.currentUserId(), within);
    }

    @Transactional(readOnly = true)
    public List<PlaceEnrichmentTargetView> findTargets(List<PlaceId> placeIds) {
        if (placeIds.isEmpty()) {
            return List.of();
        }
        return enrichmentRepository
                .findEnrichmentTargets(currentUserProvider.currentUserId(), placeIds)
                .stream()
                .map(ManagePlaceEnrichment::toTargetView)
                .toList();
    }

    @Transactional
    public PlaceEnrichmentResultView applyEnrichment(PlaceEnrichmentCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        UserId userId = currentUserProvider.currentUserId();
        PlaceEnrichmentTarget current =
                enrichmentRepository
                        .findEnrichmentTargets(userId, List.of(command.placeId()))
                        .stream()
                        .findFirst()
                        .orElseThrow(() ->
                                new NoSuchElementException(
                                        "Place not found: " + command.placeId().value()));

        boolean upgradeCoords =
                command.refinedCoordinates() != null
                        && current.coordSource() == CoordSource.TAKEOUT_S2_APPROX;
        PlaceCategory candidateCategory = command.category();
        boolean upgradeCategory =
                candidateCategory != null
                        && candidateCategory != PlaceCategory.UNCATEGORIZED
                        && current.categorySource() != CategorySource.MANUAL
                        && (current.categorySource() != CategorySource.OPEN_CATALOG
                                || current.category() != candidateCategory);
        PlaceCategory effectiveCategory =
                upgradeCategory ? Objects.requireNonNull(candidateCategory) : current.category();
        List<ListKind> listKinds = membershipRepository.findMembershipListKinds(command.placeId());
        DerivedRole nextDerivedRole = DerivedRoleResolver.resolve(effectiveCategory, listKinds);

        String photoUrl = RegionCodeNormalizer.trimToNull(command.photoUrl());
        String candidateName = RegionCodeNormalizer.trimToNull(command.resolvedCanonicalName());
        String upgradedCanonicalName =
                candidateName != null
                                && CoordinateTextParser.isCoordinateOnlyText(
                                        current.canonicalName())
                                && !CoordinateTextParser.isCoordinateOnlyText(candidateName)
                        ? candidateName
                        : null;
        boolean photoAdded =
                photoUrl != null && (current.photoUrl() == null || current.photoUrl().isBlank());

        enrichmentRepository.applyPlaceEnrichment(
                userId,
                new PlaceEnrichmentUpdate(
                        command.placeId(),
                        upgradedCanonicalName,
                        upgradeCoords ? command.refinedCoordinates() : null,
                        RegionCodeNormalizer.trimToNull(command.osmId()),
                        upgradeCategory ? effectiveCategory : null,
                        upgradeCategory
                                ? RegionCodeNormalizer.trimToNull(command.subcategory())
                                : null,
                        nextDerivedRole,
                        RegionCodeNormalizer.trimToNull(command.cityName()),
                        photoUrl,
                        RegionCodeNormalizer.trimToNull(command.openingHoursJson())));

        return new PlaceEnrichmentResultView(
                command.placeId(), upgradeCoords, upgradeCategory, photoAdded);
    }

    @Transactional
    public int applyHeuristicCategories(List<HeuristicCategoryCommand> commands) {
        List<HeuristicCategoryUpdate> updates =
                commands.stream()
                        .filter(command -> command.category() != PlaceCategory.UNCATEGORIZED)
                        .map(command ->
                                new HeuristicCategoryUpdate(
                                        command.placeId(),
                                        command.category(),
                                        command.subcategory()))
                        .toList();
        if (updates.isEmpty()) {
            return 0;
        }
        return enrichmentRepository.updateHeuristicCategories(
                currentUserProvider.currentUserId(), updates);
    }

    private static PlaceEnrichmentTargetView toTargetView(PlaceEnrichmentTarget target) {
        return new PlaceEnrichmentTargetView(
                target.placeId(),
                target.canonicalName(),
                target.coordinates(),
                target.coordSource(),
                target.category(),
                target.categorySource(),
                target.osmId(),
                target.photoUrl(),
                target.countryCode(),
                target.cityName());
    }
}
