package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.BulkVisitStatusRequest;
import com.meanderatlas.atlas.BulkVisitStatusResultView;
import com.meanderatlas.atlas.PlaceVisitStateView;
import com.meanderatlas.atlas.RestoreVisitStatesRequest;
import com.meanderatlas.atlas.RestoreVisitStatesResultView;
import com.meanderatlas.atlas.UpdatePlaceVisitStatusRequest;
import com.meanderatlas.atlas.VisitStateSnapshotView;
import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.atlas.domain.places.PlaceVisitStateRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import com.meanderatlas.shared.VisitSource;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ManagePlaceVisitStates {

    private final PlaceRepository placeRepository;
    private final PlaceVisitStateRepository visitStateRepository;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public ManagePlaceVisitStates(
            PlaceRepository placeRepository,
            PlaceVisitStateRepository visitStateRepository,
            CurrentUserProvider currentUserProvider,
            Clock clock) {
        this.placeRepository = placeRepository;
        this.visitStateRepository = visitStateRepository;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    @Transactional
    public PlaceVisitStateView updateStatus(
            UUID rawPlaceId, UpdatePlaceVisitStatusRequest request) {
        Objects.requireNonNull(rawPlaceId, "placeId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UserId userId = currentUserProvider.currentUserId();
        PlaceId placeId = new PlaceId(rawPlaceId);
        placeRepository.requireOwned(userId, placeId);

        PlaceVisitState current =
                visitStateRepository
                        .findVisitState(userId, placeId)
                        .orElseGet(() -> PlaceVisitState.unvisited(placeId, userId));
        VisitStateSnapshotView previousSnapshot = AtlasViewMapper.toVisitStateSnapshot(current);
        PlaceVisitState updated =
                current.apply(request.status(), VisitSource.MANUAL_SINGLE, clock.instant());
        if (!updated.equals(current)) {
            visitStateRepository.upsertVisitStates(List.of(updated));
        }

        return new PlaceVisitStateView(
                updated.placeId().value(),
                updated.status(),
                updated.source(),
                updated.visitCount(),
                updated.firstVisitedAt(),
                updated.lastVisitedAt(),
                previousSnapshot);
    }

    @Transactional
    public BulkVisitStatusResultView bulkUpdateStatus(BulkVisitStatusRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        List<PlaceId> placeIds = request.placeIds().stream().distinct().map(PlaceId::new).toList();
        UserId userId = currentUserProvider.currentUserId();
        placeRepository.requireAllOwned(userId, placeIds);

        Map<PlaceId, PlaceVisitState> existingByPlaceId =
                visitStateRepository.findVisitStates(userId, placeIds).stream()
                        .collect(
                                Collectors.toUnmodifiableMap(
                                        PlaceVisitState::placeId, Function.identity()));

        Instant now = clock.instant();
        List<StateTransition> changedTransitions =
                placeIds.stream()
                        .map(id ->
                                existingByPlaceId.getOrDefault(
                                        id, PlaceVisitState.unvisited(id, userId)))
                        .map(current ->
                                new StateTransition(
                                        current,
                                        current.apply(
                                                request.targetStatus(),
                                                VisitSource.MANUAL_BULK,
                                                now)))
                        .filter(StateTransition::changed)
                        .toList();

        List<PlaceVisitState> updatedStates =
                changedTransitions.stream().map(StateTransition::updated).toList();
        if (!updatedStates.isEmpty()) {
            visitStateRepository.upsertVisitStates(updatedStates);
        }
        List<VisitStateSnapshotView> previousStates =
                changedTransitions.stream()
                        .map(StateTransition::current)
                        .map(AtlasViewMapper::toVisitStateSnapshot)
                        .toList();
        return new BulkVisitStatusResultView(updatedStates.size(), previousStates);
    }

    @Transactional
    public RestoreVisitStatesResultView restore(RestoreVisitStatesRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        UserId userId = currentUserProvider.currentUserId();
        Map<PlaceId, VisitStateSnapshotView> snapshotsById =
                request.snapshots().stream()
                        .collect(
                                Collectors.toUnmodifiableMap(
                                        snapshot -> new PlaceId(snapshot.placeId()),
                                        Function.identity(),
                                        (first, second) -> {
                                            throw new IllegalArgumentException(
                                                    "Duplicate placeId in restore snapshots: "
                                                            + first.placeId());
                                        }));
        List<PlaceId> placeIds =
                request.snapshots().stream()
                        .map(snapshot -> new PlaceId(snapshot.placeId()))
                        .toList();
        placeRepository.requireAllOwned(userId, placeIds);

        List<PlaceVisitState> restoredStates =
                placeIds.stream()
                        .map(id -> {
                            VisitStateSnapshotView snapshot =
                                    Objects.requireNonNull(snapshotsById.get(id));
                            return new PlaceVisitState(
                                    id,
                                    userId,
                                    snapshot.status(),
                                    snapshot.source(),
                                    snapshot.visitCount(),
                                    snapshot.firstVisitedAt(),
                                    snapshot.lastVisitedAt());
                        })
                        .toList();
        visitStateRepository.upsertVisitStates(restoredStates);
        return new RestoreVisitStatesResultView(restoredStates.size());
    }

    private record StateTransition(PlaceVisitState current, PlaceVisitState updated) {
        boolean changed() {
            return !updated.equals(current);
        }
    }
}
