package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.BulkAssignListRequest;
import com.meanderatlas.atlas.BulkAssignListResultView;
import com.meanderatlas.atlas.ListAssignMode;
import com.meanderatlas.atlas.domain.lists.ListPreferenceRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BulkAssignPlacesToList {

    private final PlaceRepository placeRepository;
    private final PlaceMembershipRepository membershipRepository;
    private final ListPreferenceRepository listPreferenceRepository;
    private final CurrentUserProvider currentUserProvider;

    public BulkAssignPlacesToList(
            PlaceRepository placeRepository,
            PlaceMembershipRepository membershipRepository,
            ListPreferenceRepository listPreferenceRepository,
            CurrentUserProvider currentUserProvider) {
        this.placeRepository = placeRepository;
        this.membershipRepository = membershipRepository;
        this.listPreferenceRepository = listPreferenceRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public BulkAssignListResultView execute(BulkAssignListRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        String targetListName = requireNonBlank(request.targetListName(), "targetListName");
        ListKind targetKind = resolveEditableListKind(request.listKind());
        String sourceListName = trimToNull(request.sourceListName());

        UserId userId = currentUserProvider.currentUserId();
        List<PlaceId> distinctPlaceIds =
                request.placeIds().stream().distinct().map(PlaceId::new).toList();
        placeRepository.requireAllOwned(userId, distinctPlaceIds);

        List<String> movedListNames =
                request.mode() == ListAssignMode.MOVE
                        ? membershipRepository.findNonReviewListNamesForPlaces(
                                userId, distinctPlaceIds)
                        : List.of();
        int removedCount =
                request.mode() == ListAssignMode.MOVE
                        ? membershipRepository.deleteNonReviewMemberships(
                                userId, distinctPlaceIds, sourceListName, targetListName)
                        : 0;
        membershipRepository.bulkUpsertMemberships(
                userId, distinctPlaceIds, targetListName, targetKind);
        membershipRepository.recomputeDerivedRoles(userId, distinctPlaceIds);
        if (removedCount > 0) {
            preserveEmptiedLists(
                    membershipRepository,
                    listPreferenceRepository,
                    userId,
                    movedListNames,
                    Set.of(targetListName));
        }

        return new BulkAssignListResultView(
                distinctPlaceIds.size(), removedCount, targetListName, targetKind);
    }

    static void preserveEmptiedLists(
            PlaceMembershipRepository membershipRepository,
            ListPreferenceRepository listPreferenceRepository,
            UserId userId,
            List<String> candidateListNames,
            Set<String> keptListNames) {
        candidateListNames.stream()
                .filter(listName -> !keptListNames.contains(listName))
                .filter(listName ->
                        membershipRepository.findPlaceIdsInList(userId, listName).isEmpty())
                .forEach(listName -> listPreferenceRepository.ensureDefault(userId, listName));
    }

    static ListKind resolveEditableListKind(@Nullable ListKind rawKind) {
        if (rawKind == null || rawKind == ListKind.REVIEW) {
            return ListKind.CUSTOM;
        }
        return rawKind;
    }

    static String requireNonBlank(@Nullable String raw, String field) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return trimmed;
    }

    static @Nullable String trimToNull(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
