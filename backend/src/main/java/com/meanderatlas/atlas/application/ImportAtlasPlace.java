package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.AttachCsvMembershipCommand;
import com.meanderatlas.atlas.ImportedMembership;
import com.meanderatlas.atlas.ImportedPlaceUpsertCommand;
import com.meanderatlas.atlas.InitialVisit;
import com.meanderatlas.atlas.UpsertedPlaceView;
import com.meanderatlas.atlas.domain.DerivedRoleResolver;
import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.RegionCodeNormalizer;
import com.meanderatlas.atlas.domain.places.CanonicalPlaceMatchQuery;
import com.meanderatlas.atlas.domain.places.ExternalPlaceIds;
import com.meanderatlas.atlas.domain.places.ImportedPlaceInsert;
import com.meanderatlas.atlas.domain.places.MatchedPlace;
import com.meanderatlas.atlas.domain.places.PlaceClassificationData;
import com.meanderatlas.atlas.domain.places.PlaceImportRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipUpsert;
import com.meanderatlas.atlas.domain.places.PlaceMergeUpdate;
import com.meanderatlas.atlas.domain.places.PlaceOrigin;
import com.meanderatlas.atlas.domain.places.PlaceVisitStateRepository;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import com.meanderatlas.shared.VisitSource;
import com.meanderatlas.shared.VisitStatus;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ImportAtlasPlace {

    private static final double DEDUPE_RADIUS_METERS = 50.0;
    private static final double MIN_TRIGRAM_SIMILARITY = 0.45;

    private final PlaceImportRepository importRepository;
    private final PlaceMembershipRepository membershipRepository;
    private final PlaceVisitStateRepository visitStateRepository;
    private final CurrentUserProvider currentUserProvider;

    public ImportAtlasPlace(
            PlaceImportRepository importRepository,
            PlaceMembershipRepository membershipRepository,
            PlaceVisitStateRepository visitStateRepository,
            CurrentUserProvider currentUserProvider) {
        this.importRepository = importRepository;
        this.membershipRepository = membershipRepository;
        this.visitStateRepository = visitStateRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public UpsertedPlaceView upsert(ImportedPlaceUpsertCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        UserId userId = currentUserProvider.currentUserId();
        String fallbackCountryCode =
                RegionCodeNormalizer.normalizeCountryCode(command.countryCode());
        Optional<MatchedPlace> matched =
                importRepository.findCanonicalMatch(
                        userId,
                        new CanonicalPlaceMatchQuery(
                                command.googlePlaceId(),
                                command.googleCid(),
                                command.coordinates(),
                                command.canonicalName(),
                                DEDUPE_RADIUS_METERS,
                                MIN_TRIGRAM_SIMILARITY));
        return matched.map(found -> mergeUpsert(userId, found, command, fallbackCountryCode))
                .orElseGet(() -> insertNew(userId, command, fallbackCountryCode));
    }

    @Transactional
    public Optional<PlaceId> attachCsv(AttachCsvMembershipCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        UserId userId = currentUserProvider.currentUserId();
        return importRepository
                .findByGoogleCid(userId, command.googleCid())
                .map(found -> {
                    applyMerge(
                            userId,
                            found.id(),
                            csvMergePlan(found, command),
                            command.membership(),
                            command.initialVisit());
                    return found.id();
                });
    }

    private UpsertedPlaceView insertNew(
            UserId userId,
            ImportedPlaceUpsertCommand command,
            @Nullable String fallbackCountryCode) {
        DerivedRole initialRole =
                DerivedRoleResolver.resolve(
                        command.category(), List.of(command.membership().listKind()));
        PlaceId placeId =
                importRepository.insertImportedPlace(
                        userId,
                        new ImportedPlaceInsert(
                                command.canonicalName(),
                                new PlaceOrigin(
                                        command.coordinates(),
                                        command.coordSource(),
                                        fallbackCountryCode,
                                        command.cityName()),
                                new ExternalPlaceIds(command.googlePlaceId(), command.googleCid()),
                                new PlaceClassificationData(
                                        command.category(),
                                        command.subcategory(),
                                        command.categorySource()),
                                initialRole));
        upsertMembership(userId, placeId, command.membership());
        initializeVisitState(userId, placeId, command.initialVisit());
        return new UpsertedPlaceView(placeId, true);
    }

    private UpsertedPlaceView mergeUpsert(
            UserId userId,
            MatchedPlace matched,
            ImportedPlaceUpsertCommand command,
            @Nullable String fallbackCountryCode) {
        boolean upgradeApproxCoordinates =
                matched.coordSource() == CoordSource.TAKEOUT_S2_APPROX
                        && command.coordSource() == CoordSource.TAKEOUT;
        MergePlan plan =
                new MergePlan(
                        matched.category(),
                        command.category(),
                        command.subcategory(),
                        command.categorySource(),
                        upgradeApproxCoordinates ? command.coordinates() : null,
                        upgradeApproxCoordinates ? command.coordSource() : null,
                        matched.googlePlaceId() == null ? command.googlePlaceId() : null,
                        matched.googleCid() == null ? command.googleCid() : null,
                        fallbackCountryCode,
                        canUpgradeCategory(matched, command.category()));
        applyMerge(userId, matched.id(), plan, command.membership(), command.initialVisit());
        return new UpsertedPlaceView(matched.id(), false);
    }

    private static MergePlan csvMergePlan(
            MatchedPlace matched, AttachCsvMembershipCommand command) {
        boolean upgradeApproxCoordinates =
                command.exactCoordinates() != null
                        && matched.coordSource() == CoordSource.TAKEOUT_S2_APPROX;
        return new MergePlan(
                matched.category(),
                command.category(),
                command.subcategory(),
                command.categorySource(),
                upgradeApproxCoordinates ? command.exactCoordinates() : null,
                upgradeApproxCoordinates ? CoordSource.TAKEOUT : null,
                null,
                null,
                null,
                canUpgradeCategory(matched, command.category()));
    }

    private static boolean canUpgradeCategory(
            MatchedPlace matched, PlaceCategory incomingCategory) {
        return matched.categorySource() != CategorySource.MANUAL
                && matched.category() == PlaceCategory.UNCATEGORIZED
                && incomingCategory != PlaceCategory.UNCATEGORIZED;
    }

    private void applyMerge(
            UserId userId,
            PlaceId placeId,
            MergePlan plan,
            ImportedMembership membership,
            @Nullable InitialVisit initialVisit) {
        upsertMembership(userId, placeId, membership);
        List<ListKind> allKinds = membershipRepository.findMembershipListKinds(placeId);
        PlaceCategory effectiveCategory =
                plan.upgradeCategory() ? plan.category() : plan.currentCategory();
        DerivedRole resolvedRole = DerivedRoleResolver.resolve(effectiveCategory, allKinds);
        importRepository.updatePlaceAfterMerge(
                userId,
                new PlaceMergeUpdate(
                        placeId,
                        resolvedRole,
                        plan.upgradedCoordinates(),
                        plan.upgradedCoordSource(),
                        plan.upgradeCategory()
                                ? new PlaceClassificationData(
                                        plan.category(), plan.subcategory(), plan.categorySource())
                                : null,
                        new ExternalPlaceIds(
                                plan.backfillGooglePlaceId(), plan.backfillGoogleCid()),
                        plan.fallbackCountryCode()));
        applyInitialVisitToExisting(userId, placeId, initialVisit);
    }

    private void upsertMembership(UserId userId, PlaceId placeId, ImportedMembership membership) {
        membershipRepository.upsertMembership(
                userId,
                new PlaceMembershipUpsert(
                        placeId,
                        membership.listName(),
                        membership.listKind(),
                        membership.note(),
                        membership.tags(),
                        membership.sourceUrl(),
                        membership.savedAt()));
    }

    private void initializeVisitState(
            UserId userId, PlaceId placeId, @Nullable InitialVisit initialVisit) {
        PlaceVisitState base = PlaceVisitState.unvisited(placeId, userId);
        PlaceVisitState initial =
                initialVisit == null
                        ? base
                        : base.apply(
                                initialVisit.status(),
                                initialVisit.source(),
                                initialVisit.observedAt());
        visitStateRepository.upsertVisitStates(List.of(initial));
    }

    private void applyInitialVisitToExisting(
            UserId userId, PlaceId placeId, @Nullable InitialVisit initialVisit) {
        if (initialVisit == null) {
            return;
        }
        PlaceVisitState current =
                visitStateRepository
                        .findVisitState(userId, placeId)
                        .orElseGet(() -> PlaceVisitState.unvisited(placeId, userId));
        PlaceVisitState next = applyInitialVisit(current, initialVisit);
        if (!next.equals(current)) {
            visitStateRepository.upsertVisitStates(List.of(next));
        }
    }

    private static PlaceVisitState applyInitialVisit(
            PlaceVisitState current, InitialVisit initialVisit) {
        if (initialVisit.source() == VisitSource.REVIEW
                && current.status() == VisitStatus.VISITED
                && current.source() == VisitSource.REVIEW) {
            return current;
        }
        return current.apply(
                initialVisit.status(), initialVisit.source(), initialVisit.observedAt());
    }

    private record MergePlan(
            PlaceCategory currentCategory,
            PlaceCategory category,
            @Nullable String subcategory,
            CategorySource categorySource,
            @Nullable GeoPoint upgradedCoordinates,
            @Nullable CoordSource upgradedCoordSource,
            @Nullable String backfillGooglePlaceId,
            @Nullable Long backfillGoogleCid,
            @Nullable String fallbackCountryCode,
            boolean upgradeCategory) {}
}
