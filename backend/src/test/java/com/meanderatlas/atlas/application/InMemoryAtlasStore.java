package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.places.MatchedPlace;
import com.meanderatlas.atlas.domain.places.StoredMembership;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import com.meanderatlas.shared.VisitStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public final class InMemoryAtlasStore {

    public final Map<PlaceId, MutablePlaceRecord> places = new LinkedHashMap<>();
    public final Map<PlaceId, PlaceVisitState> visitStates = new HashMap<>();
    public final Map<PlaceId, List<StoredMembership>> memberships = new HashMap<>();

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

    public VisitStatus currentStatus(PlaceId id) {
        PlaceVisitState state = visitStates.get(id);
        return state == null ? VisitStatus.UNVISITED : state.status();
    }

    public List<StoredMembership> mutableMemberships(PlaceId id) {
        return memberships.computeIfAbsent(id, _ -> new ArrayList<>());
    }

    public void putMembership(PlaceId placeId, StoredMembership membership) {
        List<StoredMembership> current = mutableMemberships(placeId);
        current.removeIf(m -> m.listName().equals(membership.listName()));
        current.add(membership);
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

        MutablePlaceRecord(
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

        MatchedPlace toMatchedPlace() {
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
