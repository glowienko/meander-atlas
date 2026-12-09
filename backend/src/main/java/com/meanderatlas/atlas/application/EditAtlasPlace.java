package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.TextValues;
import com.meanderatlas.shared.UserId;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EditAtlasPlace {

    public static final int MAX_PERSONAL_NOTE_LENGTH = 2000;

    private final PlaceRepository placeRepository;
    private final CurrentUserProvider currentUserProvider;

    public EditAtlasPlace(
            PlaceRepository placeRepository, CurrentUserProvider currentUserProvider) {
        this.placeRepository = placeRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public CategoryResult updateCategory(
            UUID rawPlaceId, PlaceCategory category, @Nullable String subcategory) {
        Objects.requireNonNull(rawPlaceId, "placeId must not be null");
        Objects.requireNonNull(category, "category must not be null");
        UserId userId = currentUserProvider.currentUserId();
        PlaceId placeId = new PlaceId(rawPlaceId);
        placeRepository.requireOwned(userId, placeId);

        String normalizedSubcategory = TextValues.trimToNull(subcategory);
        placeRepository.updateManualCategory(userId, placeId, category, normalizedSubcategory);

        return new CategoryResult(
                placeId.value(), category, normalizedSubcategory, CategorySource.MANUAL);
    }

    @Transactional
    public NoteResult updateNote(UUID rawPlaceId, @Nullable String personalNote) {
        Objects.requireNonNull(rawPlaceId, "placeId must not be null");
        String normalizedNote = TextValues.trimToNull(personalNote);
        if (normalizedNote != null && normalizedNote.length() > MAX_PERSONAL_NOTE_LENGTH) {
            throw new IllegalArgumentException(
                    "personalNote must be at most " + MAX_PERSONAL_NOTE_LENGTH + " characters");
        }
        UserId userId = currentUserProvider.currentUserId();
        PlaceId placeId = new PlaceId(rawPlaceId);
        placeRepository.requireOwned(userId, placeId);
        placeRepository.updatePersonalNote(userId, placeId, normalizedNote);
        return new NoteResult(placeId.value(), normalizedNote);
    }

    @Transactional
    public void deletePlace(UUID rawPlaceId) {
        UserId userId = currentUserProvider.currentUserId();
        PlaceId placeId = new PlaceId(rawPlaceId);
        if (!placeRepository.deletePlace(userId, placeId)) {
            throw new NoSuchElementException("Place not found: " + placeId.value());
        }
    }

    public record CategoryResult(
            UUID placeId,
            PlaceCategory category,
            @Nullable String subcategory,
            CategorySource categorySource) {}

    public record NoteResult(UUID placeId, @Nullable String personalNote) {}
}
