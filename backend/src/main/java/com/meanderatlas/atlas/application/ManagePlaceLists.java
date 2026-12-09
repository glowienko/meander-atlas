package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.PlaceMembershipView;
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
    public PlaceListsResult updateLists(UUID rawPlaceId, List<ListEntryInput> entries) {
        Objects.requireNonNull(rawPlaceId, "placeId must not be null");
        Objects.requireNonNull(entries, "entries must not be null");
        UserId userId = currentUserProvider.currentUserId();
        PlaceId placeId = new PlaceId(rawPlaceId);
        placeRepository.requireOwned(userId, placeId);

        List<PlaceListMembershipTarget> deduplicatedTargets =
                entries.stream()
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

        return new PlaceListsResult(placeId.value(), derivedRole, memberships);
    }

    @Transactional
    public BulkAssignResult bulkAssign(BulkAssignCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        String targetListName = requireNonBlank(command.targetListName(), "targetListName");
        ListKind targetKind = resolveEditableListKind(command.listKind());
        String sourceListName = TextValues.trimToNull(command.sourceListName());

        UserId userId = currentUserProvider.currentUserId();
        List<PlaceId> distinctPlaceIds =
                command.placeIds().stream().distinct().map(PlaceId::new).toList();
        placeRepository.requireAllOwned(userId, distinctPlaceIds);

        List<String> movedListNames =
                command.mode() == AssignMode.MOVE
                        ? membershipRepository.findNonReviewListNamesForPlaces(
                                userId, distinctPlaceIds)
                        : List.of();
        int removedCount =
                command.mode() == AssignMode.MOVE
                        ? membershipRepository.deleteNonReviewMemberships(
                                userId, distinctPlaceIds, sourceListName, targetListName)
                        : 0;
        membershipRepository.bulkUpsertMemberships(
                userId, distinctPlaceIds, targetListName, targetKind);
        membershipRepository.recomputeDerivedRoles(userId, distinctPlaceIds);
        if (removedCount > 0) {
            preserveEmptiedLists(userId, movedListNames, Set.of(targetListName));
        }

        return new BulkAssignResult(
                distinctPlaceIds.size(), removedCount, targetListName, targetKind);
    }

    @Transactional
    public MergeResult merge(
            String rawSourceListName,
            String rawTargetListName,
            @Nullable ListKind rawTargetListKind) {
        String source = requireNonBlank(rawSourceListName, "sourceListName");
        String target = requireNonBlank(rawTargetListName, "targetListName");
        if (source.equals(target)) {
            throw new IllegalArgumentException(
                    "sourceListName and targetListName must be different");
        }
        UserId userId = currentUserProvider.currentUserId();
        List<PlaceId> affectedPlaces = membershipRepository.findPlaceIdsInList(userId, source);
        ListKind targetKind = resolveTargetKind(userId, target, rawTargetListKind);
        int removedCount =
                affectedPlaces.isEmpty()
                        ? 0
                        : membershipRepository.mergeListMemberships(
                                userId, source, target, targetKind);
        listPreferenceRepository.deleteByListName(userId, source);
        if (!affectedPlaces.isEmpty()) {
            membershipRepository.recomputeDerivedRoles(userId, affectedPlaces);
        }
        return new MergeResult(source, target, targetKind, affectedPlaces.size(), removedCount);
    }

    @Transactional
    public DeleteResult delete(String rawListName, DeleteMode mode) {
        String listName = requireNonBlank(rawListName, "listName");
        Objects.requireNonNull(mode, "mode must not be null");
        UserId userId = currentUserProvider.currentUserId();
        List<PlaceId> affectedPlaces = membershipRepository.findPlaceIdsInList(userId, listName);
        listPreferenceRepository.deleteByListName(userId, listName);
        if (mode == DeleteMode.DELETE_PLACES) {
            int deletedPlaces = placeRepository.deletePlaces(userId, affectedPlaces);
            return new DeleteResult(listName, mode, deletedPlaces, deletedPlaces);
        }
        int removedMemberships = membershipRepository.deleteListMemberships(userId, listName);
        if (!affectedPlaces.isEmpty()) {
            membershipRepository.recomputeDerivedRoles(userId, affectedPlaces);
        }
        return new DeleteResult(listName, mode, removedMemberships, 0);
    }

    @Transactional
    public ListPreference updatePreference(ListPreference preference) {
        Objects.requireNonNull(preference, "preference must not be null");
        listPreferenceRepository.upsert(currentUserProvider.currentUserId(), preference);
        return preference;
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

    private static PlaceListMembershipTarget toTarget(ListEntryInput entry) {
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

    public enum AssignMode {
        ADD,
        MOVE
    }

    public enum DeleteMode {
        REMOVE_LIST_ONLY,
        DELETE_PLACES
    }

    public record ListEntryInput(String listName, @Nullable ListKind listKind) {}

    public record PlaceListsResult(
            UUID placeId, DerivedRole derivedRole, List<PlaceMembershipView> memberships) {

        public PlaceListsResult {
            memberships = List.copyOf(memberships);
        }
    }

    public record BulkAssignCommand(
            List<UUID> placeIds,
            String targetListName,
            @Nullable ListKind listKind,
            AssignMode mode,
            @Nullable String sourceListName) {

        public BulkAssignCommand {
            placeIds = List.copyOf(placeIds);
        }
    }

    public record BulkAssignResult(
            int assignedCount, int removedCount, String targetListName, ListKind listKind) {}

    public record MergeResult(
            String sourceListName,
            String targetListName,
            ListKind targetListKind,
            int updatedPlaceCount,
            int removedSourceMemberships) {}

    public record DeleteResult(
            String listName, DeleteMode mode, int affectedMemberships, int deletedPlaces) {}
}
