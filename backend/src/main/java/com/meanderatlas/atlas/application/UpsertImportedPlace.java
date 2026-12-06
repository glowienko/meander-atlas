package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.ImportedPlaceUpsertCommand;
import com.meanderatlas.atlas.UpsertedPlaceView;
import com.meanderatlas.atlas.application.ImportedPlaceMerger.ExistingPlaceMerge;
import com.meanderatlas.atlas.application.ImportedPlaceMerger.InitialVisitDetails;
import com.meanderatlas.atlas.application.ImportedPlaceMerger.MembershipDetails;
import com.meanderatlas.atlas.domain.DerivedRoleResolver;
import com.meanderatlas.atlas.domain.RegionCodeNormalizer;
import com.meanderatlas.atlas.domain.places.CanonicalPlaceMatchQuery;
import com.meanderatlas.atlas.domain.places.ExternalPlaceIds;
import com.meanderatlas.atlas.domain.places.ImportedPlaceInsert;
import com.meanderatlas.atlas.domain.places.MatchedPlace;
import com.meanderatlas.atlas.domain.places.PlaceClassificationData;
import com.meanderatlas.atlas.domain.places.PlaceImportRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipUpsert;
import com.meanderatlas.atlas.domain.places.PlaceOrigin;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UpsertImportedPlace {

    private static final double DEDUPE_RADIUS_METERS = 50.0;
    private static final double MIN_TRIGRAM_SIMILARITY = 0.45;

    private final PlaceImportRepository importRepository;
    private final PlaceMembershipRepository membershipRepository;
    private final CurrentUserProvider currentUserProvider;
    private final ImportedPlaceMerger placeMerger;

    public UpsertImportedPlace(
            PlaceImportRepository importRepository,
            PlaceMembershipRepository membershipRepository,
            CurrentUserProvider currentUserProvider,
            ImportedPlaceMerger placeMerger) {
        this.importRepository = importRepository;
        this.membershipRepository = membershipRepository;
        this.currentUserProvider = currentUserProvider;
        this.placeMerger = placeMerger;
    }

    @Transactional
    public UpsertedPlaceView execute(ImportedPlaceUpsertCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        UserId userId = currentUserProvider.currentUserId();
        String fallbackCountryCode =
                RegionCodeNormalizer.normalizeCountryCode(command.countryCode());
        MembershipDetails membership = MembershipDetails.from(command);
        InitialVisitDetails initialVisit = InitialVisitDetails.from(command);

        return importRepository
                .findCanonicalMatch(
                        userId,
                        new CanonicalPlaceMatchQuery(
                                command.googlePlaceId(),
                                command.googleCid(),
                                command.coordinates(),
                                command.canonicalName(),
                                DEDUPE_RADIUS_METERS,
                                MIN_TRIGRAM_SIMILARITY))
                .map(matched ->
                        mergeExisting(
                                userId,
                                matched,
                                command,
                                membership,
                                fallbackCountryCode,
                                initialVisit))
                .orElseGet(() ->
                        insertNew(userId, command, membership, fallbackCountryCode, initialVisit));
    }

    private UpsertedPlaceView insertNew(
            UserId userId,
            ImportedPlaceUpsertCommand command,
            MembershipDetails membership,
            @Nullable String fallbackCountryCode,
            @Nullable InitialVisitDetails initialVisit) {
        DerivedRole initialRole =
                DerivedRoleResolver.resolve(command.category(), List.of(command.listKind()));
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
        placeMerger.initializeVisitState(userId, placeId, initialVisit);
        return new UpsertedPlaceView(placeId, true);
    }

    private UpsertedPlaceView mergeExisting(
            UserId userId,
            MatchedPlace matched,
            ImportedPlaceUpsertCommand command,
            MembershipDetails membership,
            @Nullable String fallbackCountryCode,
            @Nullable InitialVisitDetails initialVisit) {
        placeMerger.mergeIntoExisting(
                userId,
                ExistingPlaceMerge.forUpsert(
                        matched, command, membership, fallbackCountryCode, initialVisit));
        return new UpsertedPlaceView(matched.id(), false);
    }
}
