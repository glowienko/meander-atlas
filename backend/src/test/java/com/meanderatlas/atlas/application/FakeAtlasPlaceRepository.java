package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.domain.DerivedRoleResolver;
import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.places.CanonicalPlaceMatchQuery;
import com.meanderatlas.atlas.domain.places.ExternalPlaceIds;
import com.meanderatlas.atlas.domain.places.HeuristicCategoryUpdate;
import com.meanderatlas.atlas.domain.places.ImportedPlaceInsert;
import com.meanderatlas.atlas.domain.places.MatchedPlace;
import com.meanderatlas.atlas.domain.places.PlaceClassificationData;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentRepository;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentTarget;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentUpdate;
import com.meanderatlas.atlas.domain.places.PlaceImportRepository;
import com.meanderatlas.atlas.domain.places.PlaceListMembershipTarget;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipUpsert;
import com.meanderatlas.atlas.domain.places.PlaceMergeUpdate;
import com.meanderatlas.atlas.domain.places.PlaceOrigin;
import com.meanderatlas.atlas.domain.places.PlaceQueryFilter;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.atlas.domain.places.PlaceVisitStateRepository;
import com.meanderatlas.atlas.domain.places.StoredMembership;
import com.meanderatlas.atlas.domain.places.StoredPlace;
import com.meanderatlas.atlas.domain.places.TimelineMatchCandidate;
import com.meanderatlas.atlas.domain.places.TimelineMatchCandidate.MatchConfidence;
import com.meanderatlas.atlas.domain.places.TimelineMatchRepository;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import com.meanderatlas.shared.VisitStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public final class FakeAtlasPlaceRepository
        implements PlaceRepository,
                PlaceVisitStateRepository,
                PlaceMembershipRepository,
                PlaceImportRepository,
                TimelineMatchRepository,
                PlaceEnrichmentRepository {

    private static final double EARTH_RADIUS_METERS = 6_371_000.0;

    private final Map<PlaceId, MutablePlaceRecord> places = new LinkedHashMap<>();
    private final Map<PlaceId, PlaceVisitState> visitStates = new HashMap<>();
    private final Map<PlaceId, List<StoredMembership>> memberships = new HashMap<>();

    public MutablePlaceRecord place(PlaceId id) {
        return Objects.requireNonNull(places.get(id));
    }

    public PlaceVisitState visitState(PlaceId id) {
        return Objects.requireNonNull(visitStates.get(id));
    }

    public List<StoredMembership> membershipsOf(PlaceId id) {
        return List.copyOf(memberships.getOrDefault(id, List.of()));
    }

    public int placeCount() {
        return places.size();
    }

    @Override
    public List<StoredPlace> findPlaces(UserId userId, PlaceQueryFilter filter) {
        return List.of();
    }

    @Override
    public Optional<PlaceVisitState> findVisitState(UserId userId, PlaceId placeId) {
        return Optional.ofNullable(visitStates.get(placeId));
    }

    @Override
    public List<PlaceVisitState> findVisitStates(UserId userId, List<PlaceId> placeIds) {
        return placeIds.stream().map(visitStates::get).filter(Objects::nonNull).toList();
    }

    @Override
    public boolean existsPlaceForUser(UserId userId, PlaceId placeId) {
        MutablePlaceRecord record = places.get(placeId);
        return record != null && record.userId.equals(userId);
    }

    @Override
    public Set<PlaceId> findOwnedPlaceIds(UserId userId, List<PlaceId> placeIds) {
        return placeIds.stream()
                .filter(id -> existsPlaceForUser(userId, id))
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public void upsertVisitStates(List<PlaceVisitState> states) {
        states.forEach(state -> visitStates.put(state.placeId(), state));
    }

    @Override
    public Optional<MatchedPlace> findCanonicalMatch(
            UserId userId, CanonicalPlaceMatchQuery query) {
        String googlePlaceId = query.googlePlaceId();
        Long googleCid = query.googleCid();
        if (googlePlaceId != null) {
            Optional<MatchedPlace> byPlaceId =
                    places.values().stream()
                            .filter(p -> p.userId.equals(userId))
                            .filter(p -> googlePlaceId.equals(p.googlePlaceId))
                            .map(MutablePlaceRecord::toMatchedPlace)
                            .findFirst();
            if (byPlaceId.isPresent()) {
                return byPlaceId;
            }
        }
        if (googleCid != null) {
            Optional<MatchedPlace> byCid = findByGoogleCid(userId, googleCid);
            if (byCid.isPresent()) {
                return byCid;
            }
        }
        return places.values().stream()
                .filter(p -> p.userId.equals(userId))
                .filter(p ->
                        distanceMeters(p.coordinates, query.coordinates()) <= query.radiusMeters())
                .filter(p -> p.canonicalName.equalsIgnoreCase(query.canonicalName()))
                .map(MutablePlaceRecord::toMatchedPlace)
                .findFirst();
    }

    @Override
    public Optional<MatchedPlace> findByGoogleCid(UserId userId, long googleCid) {
        return places.values().stream()
                .filter(p -> p.userId.equals(userId))
                .filter(p -> Objects.equals(p.googleCid, googleCid))
                .map(MutablePlaceRecord::toMatchedPlace)
                .findFirst();
    }

    @Override
    public PlaceId insertImportedPlace(UserId userId, ImportedPlaceInsert insert) {
        PlaceOrigin origin = insert.origin();
        if (origin.coordSource() == CoordSource.GOOGLE_TEMP) {
            throw new IllegalArgumentException(
                    "GOOGLE_TEMP coordinates require explicit expiration TTL");
        }
        PlaceId id = PlaceId.random();
        ExternalPlaceIds externalIds = insert.externalIds();
        PlaceClassificationData classification = insert.classification();
        places.put(
                id,
                new MutablePlaceRecord(
                        id,
                        userId,
                        insert.canonicalName(),
                        origin.coordinates(),
                        origin.coordSource(),
                        externalIds.googlePlaceId(),
                        externalIds.googleCid(),
                        classification.category(),
                        classification.subcategory(),
                        classification.categorySource(),
                        insert.derivedRole(),
                        origin.fallbackCountryCode(),
                        origin.cityName()));
        return id;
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
        return insertImportedPlace(
                userId,
                new ImportedPlaceInsert(
                        canonicalName,
                        new PlaceOrigin(coordinates, coordSource, fallbackCountryCode, cityName),
                        new ExternalPlaceIds(googlePlaceId, googleCid),
                        new PlaceClassificationData(category, subcategory, categorySource),
                        derivedRole));
    }

    @Override
    public void upsertMembership(UserId userId, PlaceMembershipUpsert upsert) {
        PlaceId placeId = upsert.placeId();
        String listName = upsert.listName();
        ListKind listKind = upsert.listKind();
        List<StoredMembership> current =
                memberships.computeIfAbsent(placeId, _ -> new ArrayList<>());
        ListKind existingKind =
                current.stream()
                        .filter(m -> m.listName().equals(listName))
                        .map(StoredMembership::listKind)
                        .findFirst()
                        .orElse(listKind);
        current.removeIf(m -> m.listName().equals(listName));
        current.add(
                new StoredMembership(
                        placeId,
                        listName,
                        strongestKind(existingKind, listKind),
                        upsert.note(),
                        upsert.tags(),
                        upsert.sourceUrl(),
                        upsert.savedAt()));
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
        upsertMembership(
                userId,
                new PlaceMembershipUpsert(
                        placeId, listName, listKind, note, tags, sourceUrl, savedAt));
    }

    private static ListKind strongestKind(ListKind existing, ListKind incoming) {
        return kindRank(incoming) > kindRank(existing) ? incoming : existing;
    }

    private static int kindRank(ListKind kind) {
        return switch (kind) {
            case STARRED -> 5;
            case FAVORITE -> 4;
            case WANT_TO_GO -> 3;
            case CUSTOM -> 2;
            case REVIEW -> 1;
        };
    }

    @Override
    public List<ListKind> findMembershipListKinds(PlaceId placeId) {
        return memberships.getOrDefault(placeId, List.of()).stream()
                .map(StoredMembership::listKind)
                .distinct()
                .toList();
    }

    @Override
    public void updatePlaceAfterMerge(UserId userId, PlaceMergeUpdate update) {
        MutablePlaceRecord record = place(update.placeId());
        record.derivedRole = update.derivedRole();
        if (update.upgradedCoordinates() != null && update.upgradedCoordSource() != null) {
            record.coordinates = update.upgradedCoordinates();
            record.coordSource = update.upgradedCoordSource();
            if (update.fallbackCountryCode() != null) {
                record.countryCode = update.fallbackCountryCode();
            }
        }
        PlaceClassificationData classification = update.upgradedClassification();
        if (classification != null) {
            record.category = classification.category();
            record.subcategory = classification.subcategory();
            record.categorySource = classification.categorySource();
        }
        ExternalPlaceIds backfillIds = update.backfillIds();
        if (record.googlePlaceId == null && backfillIds.googlePlaceId() != null) {
            record.googlePlaceId = backfillIds.googlePlaceId();
        }
        if (record.googleCid == null && backfillIds.googleCid() != null) {
            record.googleCid = backfillIds.googleCid();
        }
        if (record.countryCode == null && update.fallbackCountryCode() != null) {
            record.countryCode = update.fallbackCountryCode();
        }
    }

    @Override
    public List<PlaceId> findPlaceIdsNeedingEnrichment(
            UserId userId, @Nullable List<PlaceId> within) {
        return places.values().stream()
                .filter(p -> p.userId.equals(userId))
                .filter(p -> within == null || within.contains(p.id))
                .filter(p ->
                        p.coordSource == CoordSource.TAKEOUT_S2_APPROX
                                || (p.coordSource == CoordSource.TAKEOUT
                                        && (p.categorySource == CategorySource.HEURISTIC
                                                || p.photoUrl == null
                                                || p.osmId == null)))
                .map(p -> p.id)
                .toList();
    }

    @Override
    public Optional<TimelineMatchCandidate> findTimelineMatchCandidate(
            UserId userId,
            @Nullable String googlePlaceId,
            GeoPoint coordinates,
            double exactRadiusMeters,
            double triageMaxRadiusMeters) {
        if (googlePlaceId != null) {
            Optional<TimelineMatchCandidate> byPlaceId =
                    places.values().stream()
                            .filter(p -> p.userId.equals(userId))
                            .filter(p -> googlePlaceId.equals(p.googlePlaceId))
                            .map(p -> toTimelineCandidate(p, MatchConfidence.EXACT))
                            .findFirst();
            if (byPlaceId.isPresent()) {
                return byPlaceId;
            }
        }
        Optional<TimelineMatchCandidate> exact =
                places.values().stream()
                        .filter(p -> p.userId.equals(userId))
                        .filter(p ->
                                distanceMeters(p.coordinates, coordinates) <= exactRadiusMeters)
                        .sorted((a, b) ->
                                Double.compare(
                                        distanceMeters(a.coordinates, coordinates),
                                        distanceMeters(b.coordinates, coordinates)))
                        .map(p -> toTimelineCandidate(p, MatchConfidence.EXACT))
                        .findFirst();
        if (exact.isPresent()) {
            return exact;
        }
        return places.values().stream()
                .filter(p -> p.userId.equals(userId))
                .filter(p -> currentStatus(p.id) == VisitStatus.UNVISITED)
                .filter(p -> {
                    double d = distanceMeters(p.coordinates, coordinates);
                    return d > exactRadiusMeters && d <= triageMaxRadiusMeters;
                })
                .sorted((a, b) ->
                        Double.compare(
                                distanceMeters(a.coordinates, coordinates),
                                distanceMeters(b.coordinates, coordinates)))
                .map(p -> toTimelineCandidate(p, MatchConfidence.TRIAGE))
                .findFirst();
    }

    @Override
    public void backfillGooglePlaceId(UserId userId, PlaceId placeId, String googlePlaceId) {
        MutablePlaceRecord record = places.get(placeId);
        if (record != null && record.userId.equals(userId) && record.googlePlaceId == null) {
            record.googlePlaceId = googlePlaceId;
        }
    }

    @Override
    public List<PlaceEnrichmentTarget> findEnrichmentTargets(
            UserId userId, List<PlaceId> placeIds) {
        return placeIds.stream()
                .distinct()
                .map(places::get)
                .filter(Objects::nonNull)
                .filter(p -> p.userId.equals(userId))
                .map(p ->
                        new PlaceEnrichmentTarget(
                                p.id,
                                p.canonicalName,
                                p.coordinates,
                                p.coordSource,
                                p.category,
                                p.categorySource,
                                p.osmId,
                                p.photoUrl,
                                p.countryCode,
                                p.cityName))
                .toList();
    }

    @Override
    public void applyPlaceEnrichment(UserId userId, PlaceEnrichmentUpdate update) {
        PlaceId placeId = update.placeId();
        String upgradedCanonicalName = update.upgradedCanonicalName();
        GeoPoint refinedCoordinates = update.upgradedCoordinates();
        String osmId = update.osmId();
        PlaceCategory category = update.upgradedCategory();
        String subcategory = update.upgradedSubcategory();
        DerivedRole derivedRole = update.derivedRole();
        String cityName = update.cityName();
        String photoUrl = update.photoUrl();
        String openingHoursJson = update.openingHoursJson();
        MutablePlaceRecord record = place(placeId);
        if (!record.userId.equals(userId)) {
            return;
        }
        if (upgradedCanonicalName != null) {
            record.canonicalName = upgradedCanonicalName;
        }
        if (refinedCoordinates != null && record.coordSource == CoordSource.TAKEOUT_S2_APPROX) {
            record.coordinates = refinedCoordinates;
            record.coordSource = CoordSource.OPEN_CATALOG;
        }
        if (osmId != null) {
            record.osmId = osmId;
        }
        if (category != null && record.categorySource != CategorySource.MANUAL) {
            record.category = category;
            record.subcategory = subcategory;
            record.categorySource = CategorySource.OPEN_CATALOG;
        }
        record.derivedRole = derivedRole;
        if ((record.cityName == null || record.cityName.isBlank()) && cityName != null) {
            record.cityName = cityName;
        }
        if ((record.photoUrl == null || record.photoUrl.isBlank()) && photoUrl != null) {
            record.photoUrl = photoUrl;
        }
        if (openingHoursJson != null) {
            record.openingHoursJson = openingHoursJson;
        }
    }

    @Override
    public int updateHeuristicCategories(UserId userId, List<HeuristicCategoryUpdate> updates) {
        return 0;
    }

    @Override
    public boolean deletePlace(UserId userId, PlaceId placeId) {
        return false;
    }

    @Override
    public int deletePlaces(UserId userId, List<PlaceId> placeIds) {
        return 0;
    }

    @Override
    public List<PlaceId> findPlaceIdsInList(UserId userId, String listName) {
        return List.of();
    }

    @Override
    public Optional<ListKind> findStrongestListKind(UserId userId, String listName) {
        return Optional.empty();
    }

    @Override
    public int mergeListMemberships(
            UserId userId, String sourceListName, String targetListName, ListKind targetKind) {
        return 0;
    }

    @Override
    public int deleteListMemberships(UserId userId, String listName) {
        return 0;
    }

    private TimelineMatchCandidate toTimelineCandidate(
            MutablePlaceRecord record, MatchConfidence confidence) {
        PlaceVisitState state =
                visitStates.getOrDefault(
                        record.id, PlaceVisitState.unvisited(record.id, record.userId));
        return new TimelineMatchCandidate(record.id, record.googlePlaceId, state, confidence);
    }

    private VisitStatus currentStatus(PlaceId id) {
        PlaceVisitState state = visitStates.get(id);
        return state == null ? VisitStatus.UNVISITED : state.status();
    }

    private static double distanceMeters(GeoPoint a, GeoPoint b) {
        double lat1 = Math.toRadians(a.latitude());
        double lat2 = Math.toRadians(b.latitude());
        double dLat = lat2 - lat1;
        double dLng = Math.toRadians(b.longitude() - a.longitude());
        double h =
                Math.sin(dLat / 2) * Math.sin(dLat / 2)
                        + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.sqrt(h));
    }

    @Override
    public void updateManualCategory(
            UserId userId, PlaceId placeId, PlaceCategory category, @Nullable String subcategory) {
        MutablePlaceRecord record = places.get(placeId);
        if (record != null && record.userId.equals(userId)) {
            record.category = category;
            record.subcategory = subcategory;
            record.categorySource = CategorySource.MANUAL;
        }
    }

    @Override
    public void updatePersonalNote(UserId userId, PlaceId placeId, @Nullable String personalNote) {
        MutablePlaceRecord record = places.get(placeId);
        if (record != null && record.userId.equals(userId)) {
            record.personalNote = personalNote;
        }
    }

    @Override
    public int deleteNonReviewMemberships(
            UserId userId,
            List<PlaceId> placeIds,
            @Nullable String sourceListName,
            String excludedListName) {
        int removed = 0;
        for (PlaceId placeId : placeIds) {
            List<StoredMembership> list = memberships.get(placeId);
            if (list != null) {
                int before = list.size();
                list.removeIf(m ->
                        m.listKind() != ListKind.REVIEW
                                && !m.listName().equals(excludedListName)
                                && (sourceListName == null || m.listName().equals(sourceListName)));
                removed += before - list.size();
            }
        }
        return removed;
    }

    @Override
    public void bulkUpsertMemberships(
            UserId userId, List<PlaceId> placeIds, String listName, ListKind listKind) {
        placeIds.forEach(placeId -> forceMembershipKind(placeId, listName, listKind));
    }

    private void forceMembershipKind(PlaceId placeId, String listName, ListKind listKind) {
        List<StoredMembership> current =
                memberships.computeIfAbsent(placeId, _ -> new ArrayList<>());
        StoredMembership existing =
                current.stream()
                        .filter(m -> m.listName().equals(listName))
                        .findFirst()
                        .orElse(null);
        current.removeIf(m -> m.listName().equals(listName));
        current.add(
                existing == null
                        ? new StoredMembership(placeId, listName, listKind, null, null, null, null)
                        : new StoredMembership(
                                existing.placeId(),
                                existing.listName(),
                                listKind,
                                existing.note(),
                                existing.tags(),
                                existing.sourceUrl(),
                                existing.savedAt()));
    }

    @Override
    public void replaceNonReviewMemberships(
            UserId userId, PlaceId placeId, List<PlaceListMembershipTarget> targets) {
        Set<String> keep =
                targets.stream()
                        .map(PlaceListMembershipTarget::listName)
                        .collect(Collectors.toSet());
        List<StoredMembership> current =
                memberships.computeIfAbsent(placeId, _ -> new ArrayList<>());
        current.removeIf(m -> m.listKind() != ListKind.REVIEW && !keep.contains(m.listName()));
        targets.forEach(t -> forceMembershipKind(placeId, t.listName(), t.listKind()));
    }

    @Override
    public List<StoredMembership> findMembershipsForPlace(UserId userId, PlaceId placeId) {
        return List.copyOf(memberships.getOrDefault(placeId, List.of()));
    }

    @Override
    public DerivedRole recomputeDerivedRole(UserId userId, PlaceId placeId) {
        MutablePlaceRecord record = Objects.requireNonNull(places.get(placeId));
        record.derivedRole =
                DerivedRoleResolver.resolve(record.category, findMembershipListKinds(placeId));
        return record.derivedRole;
    }

    @Override
    public void recomputeDerivedRoles(UserId userId, List<PlaceId> placeIds) {
        placeIds.forEach(placeId -> recomputeDerivedRole(userId, placeId));
    }

    public static final class MutablePlaceRecord {
        public final PlaceId id;
        public final UserId userId;
        public String canonicalName;
        public GeoPoint coordinates;
        public CoordSource coordSource;
        public @Nullable String googlePlaceId;
        public @Nullable Long googleCid;
        public @Nullable String osmId;
        public @Nullable String photoUrl;
        public @Nullable String personalNote;
        public PlaceCategory category;
        public @Nullable String subcategory;
        public CategorySource categorySource;
        public DerivedRole derivedRole;
        public @Nullable String countryCode;
        public @Nullable String cityName;
        public @Nullable String openingHoursJson;

        private MutablePlaceRecord(
                PlaceId id,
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
                @Nullable String countryCode,
                @Nullable String cityName) {
            this.id = id;
            this.userId = userId;
            this.canonicalName = canonicalName;
            this.coordinates = coordinates;
            this.coordSource = coordSource;
            this.googlePlaceId = googlePlaceId;
            this.googleCid = googleCid;
            this.category = category;
            this.subcategory = subcategory;
            this.categorySource = categorySource;
            this.derivedRole = derivedRole;
            this.countryCode = countryCode;
            this.cityName = cityName;
        }

        private MatchedPlace toMatchedPlace() {
            return new MatchedPlace(
                    id,
                    category,
                    categorySource,
                    coordSource,
                    googlePlaceId,
                    googleCid,
                    countryCode,
                    (UUID) null);
        }
    }
}
