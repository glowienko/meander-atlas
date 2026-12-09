package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.PlaceCategoryStateView;
import com.meanderatlas.atlas.PlaceNoteStateView;
import com.meanderatlas.atlas.UpdatePlaceCategoryRequest;
import com.meanderatlas.atlas.UpdatePlaceNoteRequest;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.TextValues;
import com.meanderatlas.shared.UserId;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EditAtlasPlace {

    private final PlaceRepository placeRepository;
    private final CurrentUserProvider currentUserProvider;

    public EditAtlasPlace(
            PlaceRepository placeRepository, CurrentUserProvider currentUserProvider) {
        this.placeRepository = placeRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public PlaceCategoryStateView updateCategory(
            UUID rawPlaceId, UpdatePlaceCategoryRequest request) {
        Objects.requireNonNull(rawPlaceId, "placeId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UserId userId = currentUserProvider.currentUserId();
        PlaceId placeId = new PlaceId(rawPlaceId);
        placeRepository.requireOwned(userId, placeId);

        String normalizedSubcategory = TextValues.trimToNull(request.subcategory());
        placeRepository.updateManualCategory(
                userId, placeId, request.category(), normalizedSubcategory);

        return new PlaceCategoryStateView(
                placeId.value(), request.category(), normalizedSubcategory, CategorySource.MANUAL);
    }

    @Transactional
    public PlaceNoteStateView updateNote(UUID rawPlaceId, UpdatePlaceNoteRequest request) {
        Objects.requireNonNull(rawPlaceId, "placeId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        String normalizedNote = TextValues.trimToNull(request.personalNote());
        if (normalizedNote != null
                && normalizedNote.length() > UpdatePlaceNoteRequest.MAX_PERSONAL_NOTE_LENGTH) {
            throw new IllegalArgumentException(
                    "personalNote must be at most "
                            + UpdatePlaceNoteRequest.MAX_PERSONAL_NOTE_LENGTH
                            + " characters");
        }
        UserId userId = currentUserProvider.currentUserId();
        PlaceId placeId = new PlaceId(rawPlaceId);
        placeRepository.requireOwned(userId, placeId);
        placeRepository.updatePersonalNote(userId, placeId, normalizedNote);
        return new PlaceNoteStateView(placeId.value(), normalizedNote);
    }

    @Transactional
    public void deletePlace(UUID rawPlaceId) {
        UserId userId = currentUserProvider.currentUserId();
        PlaceId placeId = new PlaceId(rawPlaceId);
        if (!placeRepository.deletePlace(userId, placeId)) {
            throw new NoSuchElementException("Place not found: " + placeId.value());
        }
    }
}
