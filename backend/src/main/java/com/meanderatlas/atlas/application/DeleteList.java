package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.DeleteListMode;
import com.meanderatlas.atlas.DeleteListRequest;
import com.meanderatlas.atlas.DeleteListResultView;
import com.meanderatlas.atlas.domain.lists.ListPreferenceRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeleteList {

    private final PlaceRepository placeRepository;
    private final PlaceMembershipRepository membershipRepository;
    private final ListPreferenceRepository listPreferenceRepository;
    private final CurrentUserProvider currentUserProvider;

    public DeleteList(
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
    public DeleteListResultView execute(DeleteListRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        String listName = BulkAssignPlacesToList.requireNonBlank(request.listName(), "listName");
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
}
