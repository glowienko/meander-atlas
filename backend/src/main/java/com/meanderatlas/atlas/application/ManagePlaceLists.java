package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.BulkAssignListRequest;
import com.meanderatlas.atlas.BulkAssignListResultView;
import com.meanderatlas.atlas.DeleteListMode;
import com.meanderatlas.atlas.DeleteListRequest;
import com.meanderatlas.atlas.DeleteListResultView;
import com.meanderatlas.atlas.ListAssignMode;
import com.meanderatlas.atlas.ListPreferenceRequest;
import com.meanderatlas.atlas.ListPreferenceView;
import com.meanderatlas.atlas.MergeListRequest;
import com.meanderatlas.atlas.MergeListResultView;
import com.meanderatlas.atlas.PlaceListEntryRequest;
import com.meanderatlas.atlas.PlaceListsStateView;
import com.meanderatlas.atlas.PlaceMembershipView;
import com.meanderatlas.atlas.UpdatePlaceListsRequest;
import com.meanderatlas.atlas.domain.lists.ListPreference;
import com.meanderatlas.atlas.domain.lists.ListPreferenceRepository;
import com.meanderatlas.atlas.domain.places.PlaceListMembershipTarget;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.TextValues;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ManagePlaceLists {

    private final PlaceRepository placeRepository;
    private final PlaceMembershipRepository membershipRepository;
    private final ListPreferenceRepository listPreferenceRepository;
    private final CurrentUserProvider currentUserProvider;

    public ManagePlaceLists(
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
    public PlaceListsStateView updateLists(UUID rawPlaceId, UpdatePlaceListsRequest request) {
        Objects.requireNonNull(rawPlaceId, "placeId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UserId userId = currentUserProvider.currentUserId();
        PlaceId placeId = new PlaceId(rawPlaceId);
        placeRepository.requireOwned(userId, placeId);

        List<PlaceListMembershipTarget> deduplicatedTargets =
                request.lists().stream()
                        .map(ManagePlaceLists::toTarget)
                        .collect(
                                Collectors.toUnmodifiableMap(
                                        PlaceListMembershipTarget::listName,
                                        Function.identity(),
                                        (first, _) -> first))
                        .values()
                        .stream()
                        .toList();

        List<String> previousListNames =
                membershipRepository.findNonReviewListNamesForPlaces(userId, List.of(placeId));

        membershipRepository.replaceNonReviewMemberships(userId, placeId, deduplicatedTargets);
        Set<String> targetListNames =
                deduplicatedTargets.stream()
                        .map(PlaceListMembershipTarget::listName)
                        .collect(Collectors.toUnmodifiableSet());
        preserveEmptiedLists(userId, previousListNames, targetListNames);

        DerivedRole derivedRole = membershipRepository.recomputeDerivedRole(userId, placeId);
        List<PlaceMembershipView> memberships =
                membershipRepository.findMembershipsForPlace(userId, placeId).stream()
                        .map(AtlasViewMapper::toMembershipView)
                        .toList();

        return new PlaceListsStateView(placeId.value(), derivedRole, memberships);
    }

    @Transactional
    public BulkAssignListResultView bulkAssign(BulkAssignListRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        String targetListName = requireNonBlank(request.targetListName(), "targetListName");
        ListKind targetKind = resolveEditableListKind(request.listKind());
        String sourceListName = TextValues.trimToNull(request.sourceListName());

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
            preserveEmptiedLists(userId, movedListNames, Set.of(targetListName));
        }

        return new BulkAssignListResultView(
                distinctPlaceIds.size(), removedCount, targetListName, targetKind);
    }

    @Transactional
    public MergeListResultView merge(MergeListRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        String source = requireNonBlank(request.sourceListName(), "sourceListName");
        String target = requireNonBlank(request.targetListName(), "targetListName");
        if (source.equals(target)) {
            throw new IllegalArgumentException(
                    "sourceListName and targetListName must be different");
        }
        UserId userId = currentUserProvider.currentUserId();
        List<PlaceId> affectedPlaces = membershipRepository.findPlaceIdsInList(userId, source);
        ListKind targetKind = resolveTargetKind(userId, target, request.targetListKind());
        int removedCount =
                affectedPlaces.isEmpty()
                        ? 0
                        : membershipRepository.mergeListMemberships(
                                userId, source, target, targetKind);
        listPreferenceRepository.deleteByListName(userId, source);
        if (!affectedPlaces.isEmpty()) {
            membershipRepository.recomputeDerivedRoles(userId, affectedPlaces);
        }
        return new MergeListResultView(
                source, target, targetKind, affectedPlaces.size(), removedCount);
    }

    @Transactional
    public DeleteListResultView delete(DeleteListRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        String listName = requireNonBlank(request.listName(), "listName");
        DeleteListMode mode = Objects.requireNonNull(request.mode(), "mode must not be null");
        UserId userId = currentUserProvider.currentUserId();
        List<PlaceId> affectedPlaces = membershipRepository.findPlaceIdsInList(userId, listName);
        listPreferenceRepository.deleteByListName(userId, listName);
        if (mode == DeleteListMode.DELETE_PLACES) {
            int deletedPlaces = placeRepository.deletePlaces(userId, affectedPlaces);
            return new DeleteListResultView(listName, mode, deletedPlaces, deletedPlaces);
        }
        int removedMemberships = membershipRepository.deleteListMemberships(userId, listName);
        if (!affectedPlaces.isEmpty()) {
            membershipRepository.recomputeDerivedRoles(userId, affectedPlaces);
        }
        return new DeleteListResultView(listName, mode, removedMemberships, 0);
    }

    @Transactional
    public ListPreferenceView updatePreference(ListPreferenceRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        ListPreference preference =
                new ListPreference(request.listName(), request.colorHex(), request.hidden());
        listPreferenceRepository.upsert(currentUserProvider.currentUserId(), preference);
        return new ListPreferenceView(
                preference.listName(), preference.colorHex(), preference.hidden());
    }

    private ListKind resolveTargetKind(
            UserId userId, String targetListName, @Nullable ListKind raw) {
        if (raw != null) {
            return resolveEditableListKind(raw);
        }
        return membershipRepository
                .findStrongestListKind(userId, targetListName)
                .map(ManagePlaceLists::resolveEditableListKind)
                .orElse(ListKind.CUSTOM);
    }

    private void preserveEmptiedLists(
            UserId userId, List<String> candidateListNames, Set<String> keptListNames) {
        candidateListNames.stream()
                .filter(listName -> !keptListNames.contains(listName))
                .filter(listName ->
                        membershipRepository.findPlaceIdsInList(userId, listName).isEmpty())
                .forEach(listName -> listPreferenceRepository.ensureDefault(userId, listName));
    }

    private static PlaceListMembershipTarget toTarget(PlaceListEntryRequest entry) {
        return new PlaceListMembershipTarget(
                requireNonBlank(entry.listName(), "listName"),
                resolveEditableListKind(entry.listKind()));
    }

    private static ListKind resolveEditableListKind(@Nullable ListKind rawKind) {
        if (rawKind == null || rawKind == ListKind.REVIEW) {
            return ListKind.CUSTOM;
        }
        return rawKind;
    }

    private static String requireNonBlank(@Nullable String raw, String field) {
        String trimmed = TextValues.trimToNull(raw);
        if (trimmed == null) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return trimmed;
    }
}
