package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.AttachCsvMembershipCommand;
import com.meanderatlas.atlas.ImportedPlaceUpsertCommand;
import com.meanderatlas.atlas.domain.DerivedRoleResolver;
import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.places.ExternalPlaceIds;
import com.meanderatlas.atlas.domain.places.MatchedPlace;
import com.meanderatlas.atlas.domain.places.PlaceClassificationData;
import com.meanderatlas.atlas.domain.places.PlaceImportRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipUpsert;
import com.meanderatlas.atlas.domain.places.PlaceMergeUpdate;
import com.meanderatlas.atlas.domain.places.PlaceVisitStateRepository;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import com.meanderatlas.shared.VisitSource;
import com.meanderatlas.shared.VisitStatus;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
class ImportedPlaceMerger {

    private final PlaceImportRepository importRepository;
    private final PlaceMembershipRepository membershipRepository;
    private final PlaceVisitStateRepository visitStateRepository;

    ImportedPlaceMerger(
            PlaceImportRepository importRepository,
            PlaceMembershipRepository membershipRepository,
            PlaceVisitStateRepository visitStateRepository) {
        this.importRepository = importRepository;
        this.membershipRepository = membershipRepository;
        this.visitStateRepository = visitStateRepository;
    }

    void initializeVisitState(
            UserId userId, PlaceId placeId, @Nullable InitialVisitDetails initialVisit) {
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

    void mergeIntoExisting(UserId userId, ExistingPlaceMerge merge) {
        MatchedPlace matched = merge.matched();
        MembershipDetails membership = merge.membership();
        membershipRepository.upsertMembership(
                userId,
                new PlaceMembershipUpsert(
                        matched.id(),
                        membership.listName(),
                        membership.listKind(),
                        membership.note(),
                        membership.tags(),
                        membership.sourceUrl(),
                        membership.savedAt()));

        List<ListKind> allKinds = membershipRepository.findMembershipListKinds(matched.id());

        boolean canUpgradeCategory =
                matched.categorySource() != CategorySource.MANUAL
                        && matched.category() == PlaceCategory.UNCATEGORIZED
                        && merge.incomingCategory() != PlaceCategory.UNCATEGORIZED;
        PlaceCategory effectiveCategory =
                canUpgradeCategory ? merge.incomingCategory() : matched.category();
        DerivedRole resolvedRole = DerivedRoleResolver.resolve(effectiveCategory, allKinds);

        importRepository.updatePlaceAfterMerge(
                userId,
                new PlaceMergeUpdate(
                        matched.id(),
                        resolvedRole,
                        merge.upgradedCoordinates(),
                        merge.upgradedCoordSource(),
                        canUpgradeCategory
                                ? new PlaceClassificationData(
                                        merge.incomingCategory(),
                                        merge.incomingSubcategory(),
                                        merge.incomingCategorySource())
                                : null,
                        new ExternalPlaceIds(
                                merge.googlePlaceIdToBackfill(), merge.googleCidToBackfill()),
                        merge.fallbackCountryCode()));

        applyInitialVisitToExisting(userId, matched.id(), merge.initialVisit());
    }

    private void applyInitialVisitToExisting(
            UserId userId, PlaceId placeId, @Nullable InitialVisitDetails initialVisit) {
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
            PlaceVisitState current, InitialVisitDetails initialVisit) {
        if (initialVisit.source() == VisitSource.REVIEW
                && current.status() == VisitStatus.VISITED
                && current.source() == VisitSource.REVIEW) {
            return current;
        }
        return current.apply(
                initialVisit.status(), initialVisit.source(), initialVisit.observedAt());
    }

    record MembershipDetails(
            String listName,
            ListKind listKind,
            @Nullable String note,
            @Nullable String tags,
            @Nullable String sourceUrl,
            @Nullable Instant savedAt) {

        static MembershipDetails from(ImportedPlaceUpsertCommand command) {
            return new MembershipDetails(
                    command.listName(),
                    command.listKind(),
                    command.note(),
                    command.tags(),
                    command.sourceUrl(),
                    command.savedAt());
        }

        static MembershipDetails from(AttachCsvMembershipCommand command) {
            return new MembershipDetails(
                    command.listName(),
                    command.listKind(),
                    command.note(),
                    command.tags(),
                    command.sourceUrl(),
                    command.savedAt());
        }
    }

    record InitialVisitDetails(
            VisitStatus status, VisitSource source, @Nullable Instant observedAt) {

        static @Nullable InitialVisitDetails from(ImportedPlaceUpsertCommand command) {
            return ofNullable(
                    command.initialVisitStatus(),
                    command.initialVisitSource(),
                    command.observedAt());
        }

        static @Nullable InitialVisitDetails from(AttachCsvMembershipCommand command) {
            return ofNullable(
                    command.initialVisitStatus(),
                    command.initialVisitSource(),
                    command.observedAt());
        }

        private static @Nullable InitialVisitDetails ofNullable(
                @Nullable VisitStatus status,
                @Nullable VisitSource source,
                @Nullable Instant observedAt) {
            if (status == null || source == null) {
                return null;
            }
            return new InitialVisitDetails(status, source, observedAt);
        }
    }

    record ExistingPlaceMerge(
            MatchedPlace matched,
            @Nullable GeoPoint upgradedCoordinates,
            @Nullable CoordSource upgradedCoordSource,
            PlaceCategory incomingCategory,
            @Nullable String incomingSubcategory,
            CategorySource incomingCategorySource,
            MembershipDetails membership,
            @Nullable String googlePlaceIdToBackfill,
            @Nullable Long googleCidToBackfill,
            @Nullable String fallbackCountryCode,
            @Nullable InitialVisitDetails initialVisit) {

        static ExistingPlaceMerge forUpsert(
                MatchedPlace matched,
                ImportedPlaceUpsertCommand command,
                MembershipDetails membership,
                @Nullable String fallbackCountryCode,
                @Nullable InitialVisitDetails initialVisit) {
            String backfillPlaceId =
                    matched.googlePlaceId() == null ? command.googlePlaceId() : null;
            Long backfillCid = matched.googleCid() == null ? command.googleCid() : null;
            boolean upgradeApproxCoordinates =
                    matched.coordSource() == CoordSource.TAKEOUT_S2_APPROX
                            && command.coordSource() == CoordSource.TAKEOUT;
            return new ExistingPlaceMerge(
                    matched,
                    upgradeApproxCoordinates ? command.coordinates() : null,
                    upgradeApproxCoordinates ? command.coordSource() : null,
                    command.category(),
                    command.subcategory(),
                    command.categorySource(),
                    membership,
                    backfillPlaceId,
                    backfillCid,
                    fallbackCountryCode,
                    initialVisit);
        }

        static ExistingPlaceMerge forCsvAttach(
                MatchedPlace matched,
                AttachCsvMembershipCommand command,
                MembershipDetails membership,
                @Nullable InitialVisitDetails initialVisit) {
            boolean upgradeApproxCoordinates =
                    command.exactCoordinates() != null
                            && matched.coordSource() == CoordSource.TAKEOUT_S2_APPROX;
            return new ExistingPlaceMerge(
                    matched,
                    upgradeApproxCoordinates ? command.exactCoordinates() : null,
                    upgradeApproxCoordinates ? CoordSource.TAKEOUT : null,
                    command.category(),
                    command.subcategory(),
                    command.categorySource(),
                    membership,
                    null,
                    null,
                    null,
                    initialVisit);
        }
    }
}
