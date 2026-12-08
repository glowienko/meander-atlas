package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.application.InMemoryAtlasStore.MutablePlaceRecord;
import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.places.CanonicalPlaceMatchQuery;
import com.meanderatlas.atlas.domain.places.HeuristicCategoryUpdate;
import com.meanderatlas.atlas.domain.places.ImportedPlaceInsert;
import com.meanderatlas.atlas.domain.places.MatchedPlace;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentRepository;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentTarget;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentUpdate;
import com.meanderatlas.atlas.domain.places.PlaceImportRepository;
import com.meanderatlas.atlas.domain.places.PlaceListMembershipTarget;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipUpsert;
import com.meanderatlas.atlas.domain.places.PlaceMergeUpdate;
import com.meanderatlas.atlas.domain.places.PlaceQueryFilter;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.atlas.domain.places.PlaceVisitStateRepository;
import com.meanderatlas.atlas.domain.places.StoredMembership;
import com.meanderatlas.atlas.domain.places.StoredPlace;
import com.meanderatlas.atlas.domain.places.TimelineMatchCandidate;
import com.meanderatlas.atlas.domain.places.TimelineMatchRepository;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public final class FakeAtlasPlaceRepository
        implements PlaceRepository,
                PlaceVisitStateRepository,
                PlaceMembershipRepository,
                PlaceImportRepository,
                TimelineMatchRepository,
                PlaceEnrichmentRepository {

    private final InMemoryAtlasStore store;
    private final FakePlaceRepository placeRepository;
    private final FakePlaceVisitStateRepository visitStateRepository;
    private final FakePlaceMembershipRepository membershipRepository;
    private final FakePlaceImportRepository importRepository;
    private final FakeTimelineMatchRepository timelineMatchRepository;
    private final FakePlaceEnrichmentRepository enrichmentRepository;

    public FakeAtlasPlaceRepository() {
        this.store = new InMemoryAtlasStore();
        this.placeRepository = new FakePlaceRepository(store);
        this.visitStateRepository = new FakePlaceVisitStateRepository(store);
        this.membershipRepository = new FakePlaceMembershipRepository(store);
        this.importRepository = new FakePlaceImportRepository(store);
        this.timelineMatchRepository = new FakeTimelineMatchRepository(store);
        this.enrichmentRepository = new FakePlaceEnrichmentRepository(store);
    }

    public MutablePlaceRecord place(PlaceId id) {
        return store.place(id);
    }

    public PlaceVisitState visitState(PlaceId id) {
        return store.visitState(id);
    }

    public List<StoredMembership> membershipsOf(PlaceId id) {
        return store.membershipsOf(id);
    }

    public int placeCount() {
        return store.placeCount();
    }

    public PlaceId insertImportedPlace(
            UserId userId,
            String canonicalName,
            GeoPoint coordinates,
            CoordSource coordSource,
            @Nullable String googlePlaceId,
            @Nullable Long googleCid,
            PlaceCategory category,
            @Nullable String subcategory,
            CategorySource categorySource,
            DerivedRole derivedRole,
            @Nullable String fallbackCountryCode,
            @Nullable String cityName) {
        return importRepository.insertImportedPlace(
                userId,
                canonicalName,
                coordinates,
                coordSource,
                googlePlaceId,
                googleCid,
                category,
                subcategory,
                categorySource,
                derivedRole,
                fallbackCountryCode,
                cityName);
    }

    public void upsertMembership(
            UserId userId,
            PlaceId placeId,
            String listName,
            ListKind listKind,
            @Nullable String note,
            @Nullable String tags,
            @Nullable String sourceUrl,
            @Nullable Instant savedAt) {
        membershipRepository.upsertMembership(
                userId, placeId, listName, listKind, note, tags, sourceUrl, savedAt);
    }

    @Override
    public List<StoredPlace> findPlaces(UserId userId, PlaceQueryFilter filter) {
        return placeRepository.findPlaces(userId, filter);
    }

    @Override
    public boolean existsPlaceForUser(UserId userId, PlaceId placeId) {
        return placeRepository.existsPlaceForUser(userId, placeId);
    }

    @Override
    public Set<PlaceId> findOwnedPlaceIds(UserId userId, List<PlaceId> placeIds) {
        return placeRepository.findOwnedPlaceIds(userId, placeIds);
    }

    @Override
    public void updateManualCategory(
            UserId userId, PlaceId placeId, PlaceCategory category, @Nullable String subcategory) {
        placeRepository.updateManualCategory(userId, placeId, category, subcategory);
    }

    @Override
    public void updatePersonalNote(UserId userId, PlaceId placeId, @Nullable String personalNote) {
        placeRepository.updatePersonalNote(userId, placeId, personalNote);
    }

    @Override
    public boolean deletePlace(UserId userId, PlaceId placeId) {
        return placeRepository.deletePlace(userId, placeId);
    }

    @Override
    public int deletePlaces(UserId userId, List<PlaceId> placeIds) {
        return placeRepository.deletePlaces(userId, placeIds);
    }

    @Override
    public Optional<PlaceVisitState> findVisitState(UserId userId, PlaceId placeId) {
        return visitStateRepository.findVisitState(userId, placeId);
    }

    @Override
    public List<PlaceVisitState> findVisitStates(UserId userId, List<PlaceId> placeIds) {
        return visitStateRepository.findVisitStates(userId, placeIds);
    }

    @Override
    public void upsertVisitStates(List<PlaceVisitState> states) {
        visitStateRepository.upsertVisitStates(states);
    }

    @Override
    public Optional<MatchedPlace> findCanonicalMatch(
            UserId userId, CanonicalPlaceMatchQuery query) {
        return importRepository.findCanonicalMatch(userId, query);
    }

    @Override
    public Optional<MatchedPlace> findByGoogleCid(UserId userId, long googleCid) {
        return importRepository.findByGoogleCid(userId, googleCid);
    }

    @Override
    public PlaceId insertImportedPlace(UserId userId, ImportedPlaceInsert insert) {
        return importRepository.insertImportedPlace(userId, insert);
    }

    @Override
    public void updatePlaceAfterMerge(UserId userId, PlaceMergeUpdate update) {
        importRepository.updatePlaceAfterMerge(userId, update);
    }

    @Override
    public void upsertMembership(UserId userId, PlaceMembershipUpsert upsert) {
        membershipRepository.upsertMembership(userId, upsert);
    }

    @Override
    public List<ListKind> findMembershipListKinds(PlaceId placeId) {
        return membershipRepository.findMembershipListKinds(placeId);
    }

    @Override
    public List<StoredMembership> findMembershipsForPlace(UserId userId, PlaceId placeId) {
        return membershipRepository.findMembershipsForPlace(userId, placeId);
    }

    @Override
    public int deleteNonReviewMemberships(
            UserId userId,
            List<PlaceId> placeIds,
            @Nullable String sourceListName,
            String excludedListName) {
        return membershipRepository.deleteNonReviewMemberships(
                userId, placeIds, sourceListName, excludedListName);
    }

    @Override
    public void bulkUpsertMemberships(
            UserId userId, List<PlaceId> placeIds, String listName, ListKind listKind) {
        membershipRepository.bulkUpsertMemberships(userId, placeIds, listName, listKind);
    }

    @Override
    public void replaceNonReviewMemberships(
            UserId userId, PlaceId placeId, List<PlaceListMembershipTarget> targets) {
        membershipRepository.replaceNonReviewMemberships(userId, placeId, targets);
    }

    @Override
    public DerivedRole recomputeDerivedRole(UserId userId, PlaceId placeId) {
        return membershipRepository.recomputeDerivedRole(userId, placeId);
    }

    @Override
    public void recomputeDerivedRoles(UserId userId, List<PlaceId> placeIds) {
        membershipRepository.recomputeDerivedRoles(userId, placeIds);
    }

    @Override
    public List<PlaceId> findPlaceIdsInList(UserId userId, String listName) {
        return membershipRepository.findPlaceIdsInList(userId, listName);
    }

    @Override
    public Optional<ListKind> findStrongestListKind(UserId userId, String listName) {
        return membershipRepository.findStrongestListKind(userId, listName);
    }

    @Override
    public int mergeListMemberships(
            UserId userId, String sourceListName, String targetListName, ListKind targetKind) {
        return membershipRepository.mergeListMemberships(
                userId, sourceListName, targetListName, targetKind);
    }

    @Override
    public int deleteListMemberships(UserId userId, String listName) {
        return membershipRepository.deleteListMemberships(userId, listName);
    }

    @Override
    public Optional<TimelineMatchCandidate> findTimelineMatchCandidate(
            UserId userId,
            @Nullable String googlePlaceId,
            GeoPoint coordinates,
            double exactRadiusMeters,
            double triageMaxRadiusMeters) {
        return timelineMatchRepository.findTimelineMatchCandidate(
                userId, googlePlaceId, coordinates, exactRadiusMeters, triageMaxRadiusMeters);
    }

    @Override
    public void backfillGooglePlaceId(UserId userId, PlaceId placeId, String googlePlaceId) {
        timelineMatchRepository.backfillGooglePlaceId(userId, placeId, googlePlaceId);
    }

    @Override
    public List<PlaceId> findPlaceIdsNeedingEnrichment(
            UserId userId, @Nullable List<PlaceId> within) {
        return enrichmentRepository.findPlaceIdsNeedingEnrichment(userId, within);
    }

    @Override
    public List<PlaceEnrichmentTarget> findEnrichmentTargets(
            UserId userId, List<PlaceId> placeIds) {
        return enrichmentRepository.findEnrichmentTargets(userId, placeIds);
    }

    @Override
    public void applyPlaceEnrichment(UserId userId, PlaceEnrichmentUpdate update) {
        enrichmentRepository.applyPlaceEnrichment(userId, update);
    }

    @Override
    public int updateHeuristicCategories(UserId userId, List<HeuristicCategoryUpdate> updates) {
        return enrichmentRepository.updateHeuristicCategories(userId, updates);
    }
}
