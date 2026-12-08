package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.application.InMemoryAtlasStore.MutablePlaceRecord;
import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.places.TimelineMatchCandidate;
import com.meanderatlas.atlas.domain.places.TimelineMatchCandidate.MatchConfidence;
import com.meanderatlas.atlas.domain.places.TimelineMatchRepository;
import com.meanderatlas.ingestion.domain.enrichment.GeoDistance;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import com.meanderatlas.shared.VisitStatus;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class FakeTimelineMatchRepository implements TimelineMatchRepository {

    private final InMemoryAtlasStore store;

    public FakeTimelineMatchRepository(InMemoryAtlasStore store) {
        this.store = store;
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
                    store.places.values().stream()
                            .filter(p -> p.userId.equals(userId))
                            .filter(p -> googlePlaceId.equals(p.googlePlaceId))
                            .map(p -> toTimelineCandidate(p, MatchConfidence.EXACT))
                            .findFirst();
            if (byPlaceId.isPresent()) {
                return byPlaceId;
            }
        }
        Optional<TimelineMatchCandidate> exact =
                store.places.values().stream()
                        .filter(p -> p.userId.equals(userId))
                        .filter(p ->
                                GeoDistance.metersBetween(p.coordinates, coordinates)
                                        <= exactRadiusMeters)
                        .sorted((a, b) ->
                                Double.compare(
                                        GeoDistance.metersBetween(a.coordinates, coordinates),
                                        GeoDistance.metersBetween(b.coordinates, coordinates)))
                        .map(p -> toTimelineCandidate(p, MatchConfidence.EXACT))
                        .findFirst();
        if (exact.isPresent()) {
            return exact;
        }
        return store.places.values().stream()
                .filter(p -> p.userId.equals(userId))
                .filter(p -> store.currentStatus(p.id) == VisitStatus.UNVISITED)
                .filter(p -> {
                    double d = GeoDistance.metersBetween(p.coordinates, coordinates);
                    return d > exactRadiusMeters && d <= triageMaxRadiusMeters;
                })
                .sorted((a, b) ->
                        Double.compare(
                                GeoDistance.metersBetween(a.coordinates, coordinates),
                                GeoDistance.metersBetween(b.coordinates, coordinates)))
                .map(p -> toTimelineCandidate(p, MatchConfidence.TRIAGE))
                .findFirst();
    }

    @Override
    public void backfillGooglePlaceId(UserId userId, PlaceId placeId, String googlePlaceId) {
        MutablePlaceRecord record = store.places.get(placeId);
        if (record != null && record.userId.equals(userId) && record.googlePlaceId == null) {
            record.googlePlaceId = googlePlaceId;
        }
    }

    private TimelineMatchCandidate toTimelineCandidate(
            MutablePlaceRecord record, MatchConfidence confidence) {
        PlaceVisitState state =
                store.visitStates.getOrDefault(
                        record.id, PlaceVisitState.unvisited(record.id, record.userId));
        return new TimelineMatchCandidate(record.id, record.googlePlaceId, state, confidence);
    }
}
