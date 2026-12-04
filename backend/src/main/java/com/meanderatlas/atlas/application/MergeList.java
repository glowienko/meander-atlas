package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.MergeListRequest;
import com.meanderatlas.atlas.MergeListResultView;
import com.meanderatlas.atlas.domain.lists.ListPreferenceRepository;
import com.meanderatlas.atlas.domain.places.AtlasPlaceRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MergeList {

    private final AtlasPlaceRepository placeRepository;
    private final ListPreferenceRepository listPreferenceRepository;
    private final CurrentUserProvider currentUserProvider;

    public MergeList(
            AtlasPlaceRepository placeRepository,
            ListPreferenceRepository listPreferenceRepository,
            CurrentUserProvider currentUserProvider) {
        this.placeRepository = placeRepository;
        this.listPreferenceRepository = listPreferenceRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public MergeListResultView execute(MergeListRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        String source =
                BulkAssignPlacesToList.requireNonBlank(request.sourceListName(), "sourceListName");
        String target =
                BulkAssignPlacesToList.requireNonBlank(request.targetListName(), "targetListName");
        if (source.equals(target)) {
            throw new IllegalArgumentException(
                    "sourceListName and targetListName must be different");
        }
        UserId userId = currentUserProvider.currentUserId();
        List<PlaceId> affectedPlaces = placeRepository.findPlaceIdsInList(userId, source);
        ListKind targetKind = resolveTargetKind(userId, target, request.targetListKind());
        int removedCount =
                affectedPlaces.isEmpty()
                        ? 0
                        : placeRepository.mergeListMemberships(userId, source, target, targetKind);
        listPreferenceRepository.deleteByListName(userId, source);
        if (!affectedPlaces.isEmpty()) {
            placeRepository.recomputeDerivedRoles(userId, affectedPlaces);
        }
        return new MergeListResultView(
                source, target, targetKind, affectedPlaces.size(), removedCount);
    }

    private ListKind resolveTargetKind(
            UserId userId, String targetListName, @org.jspecify.annotations.Nullable ListKind raw) {
        if (raw != null) {
            return BulkAssignPlacesToList.resolveEditableListKind(raw);
        }
        return placeRepository
                .findStrongestListKind(userId, targetListName)
                .map(BulkAssignPlacesToList::resolveEditableListKind)
                .orElse(ListKind.CUSTOM);
    }
}
