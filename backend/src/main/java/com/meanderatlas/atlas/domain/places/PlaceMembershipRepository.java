package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface PlaceMembershipRepository {

    void upsertMembership(UserId userId, PlaceMembershipUpsert upsert);

    List<ListKind> findMembershipListKinds(PlaceId placeId);

    List<StoredMembership> findMembershipsForPlace(UserId userId, PlaceId placeId);

    default List<String> findNonReviewListNamesForPlaces(UserId userId, List<PlaceId> placeIds) {
        return placeIds.stream()
                .flatMap(placeId -> findMembershipsForPlace(userId, placeId).stream())
                .filter(membership -> membership.listKind() != ListKind.REVIEW)
                .map(StoredMembership::listName)
                .distinct()
                .toList();
    }

    int deleteNonReviewMemberships(
            UserId userId,
            List<PlaceId> placeIds,
            @Nullable String sourceListName,
            String excludedListName);

    void bulkUpsertMemberships(
            UserId userId, List<PlaceId> placeIds, String listName, ListKind listKind);

    void replaceNonReviewMemberships(
            UserId userId, PlaceId placeId, List<PlaceListMembershipTarget> targets);

    DerivedRole recomputeDerivedRole(UserId userId, PlaceId placeId);

    void recomputeDerivedRoles(UserId userId, List<PlaceId> placeIds);

    List<PlaceId> findPlaceIdsInList(UserId userId, String listName);

    Optional<ListKind> findStrongestListKind(UserId userId, String listName);

    int mergeListMemberships(
            UserId userId, String sourceListName, String targetListName, ListKind targetKind);

    int deleteListMemberships(UserId userId, String listName);
}
