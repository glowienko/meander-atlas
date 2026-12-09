package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.places.PlaceVisitStateRepository;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class FakePlaceVisitStateRepository implements PlaceVisitStateRepository {

    private final InMemoryAtlasStore store;

    public FakePlaceVisitStateRepository(InMemoryAtlasStore store) {
        this.store = store;
    }

    @Override
    public Optional<PlaceVisitState> findVisitState(UserId userId, PlaceId placeId) {
        return Optional.ofNullable(store.visitStates.get(placeId));
    }

    @Override
    public List<PlaceVisitState> findVisitStates(UserId userId, List<PlaceId> placeIds) {
        return placeIds.stream().map(store.visitStates::get).filter(Objects::nonNull).toList();
    }

    @Override
    public void upsertVisitStates(List<PlaceVisitState> states) {
        states.forEach(state -> store.visitStates.put(state.placeId(), state));
    }
}
