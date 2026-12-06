package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.RestoreVisitStatesRequest;
import com.meanderatlas.atlas.RestoreVisitStatesResultView;
import com.meanderatlas.atlas.VisitStateSnapshotView;
import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.atlas.domain.places.PlaceVisitStateRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RestorePlaceVisitStates {

    private final PlaceRepository placeRepository;
    private final PlaceVisitStateRepository visitStateRepository;
    private final CurrentUserProvider currentUserProvider;

    public RestorePlaceVisitStates(
            PlaceRepository placeRepository,
            PlaceVisitStateRepository visitStateRepository,
            CurrentUserProvider currentUserProvider) {
        this.placeRepository = placeRepository;
        this.visitStateRepository = visitStateRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public RestoreVisitStatesResultView execute(RestoreVisitStatesRequest request) {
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
}
