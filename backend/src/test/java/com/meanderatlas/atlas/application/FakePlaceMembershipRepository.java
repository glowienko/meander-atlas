package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.application.InMemoryAtlasStore.MutablePlaceRecord;
import com.meanderatlas.atlas.domain.DerivedRoleResolver;
import com.meanderatlas.atlas.domain.places.PlaceListMembershipTarget;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipUpsert;
import com.meanderatlas.atlas.domain.places.StoredMembership;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public final class FakePlaceMembershipRepository implements PlaceMembershipRepository {

    private final InMemoryAtlasStore store;

    public FakePlaceMembershipRepository(InMemoryAtlasStore store) {
        this.store = store;
    }

    @Override
    public void upsertMembership(UserId userId, PlaceMembershipUpsert upsert) {
        PlaceId placeId = upsert.placeId();
        String listName = upsert.listName();
        ListKind listKind = upsert.listKind();
        ListKind existingKind =
                store.membershipsOf(placeId).stream()
                        .filter(m -> m.listName().equals(listName))
                        .map(StoredMembership::listKind)
                        .findFirst()
                        .orElse(listKind);
        store.putMembership(
                placeId,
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
        return store.membershipsOf(placeId).stream()
                .map(StoredMembership::listKind)
                .distinct()
                .toList();
    }

    @Override
    public List<StoredMembership> findMembershipsForPlace(UserId userId, PlaceId placeId) {
        return store.membershipsOf(placeId);
    }

    @Override
    public int deleteNonReviewMemberships(
            UserId userId,
            List<PlaceId> placeIds,
            @Nullable String sourceListName,
            String excludedListName) {
        int removed = 0;
        for (PlaceId placeId : placeIds) {
            List<StoredMembership> list = store.memberships.get(placeId);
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
        StoredMembership existing =
                store.membershipsOf(placeId).stream()
                        .filter(m -> m.listName().equals(listName))
                        .findFirst()
                        .orElse(null);
        store.putMembership(
                placeId,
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
        List<StoredMembership> current = store.mutableMemberships(placeId);
        current.removeIf(m -> m.listKind() != ListKind.REVIEW && !keep.contains(m.listName()));
        targets.forEach(t -> forceMembershipKind(placeId, t.listName(), t.listKind()));
    }

    @Override
    public DerivedRole recomputeDerivedRole(UserId userId, PlaceId placeId) {
        MutablePlaceRecord record = store.place(placeId);
        record.derivedRole =
                DerivedRoleResolver.resolve(record.category, findMembershipListKinds(placeId));
        return record.derivedRole;
    }

    @Override
    public void recomputeDerivedRoles(UserId userId, List<PlaceId> placeIds) {
        placeIds.forEach(placeId -> recomputeDerivedRole(userId, placeId));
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
}
