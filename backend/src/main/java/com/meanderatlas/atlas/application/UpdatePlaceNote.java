package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.PlaceNoteStateView;
import com.meanderatlas.atlas.UpdatePlaceNoteRequest;
import com.meanderatlas.atlas.domain.places.AtlasPlaceRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UpdatePlaceNote {

    private final AtlasPlaceRepository placeRepository;
    private final CurrentUserProvider currentUserProvider;

    public UpdatePlaceNote(
            AtlasPlaceRepository placeRepository, CurrentUserProvider currentUserProvider) {
        this.placeRepository = placeRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public PlaceNoteStateView execute(UUID rawPlaceId, UpdatePlaceNoteRequest request) {
        Objects.requireNonNull(rawPlaceId, "placeId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        String normalizedNote =
                Optional.ofNullable(request.personalNote())
                        .map(String::trim)
                        .filter(note -> !note.isEmpty())
                        .orElse(null);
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
}
