package com.meanderatlas.atlas;

import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

public record UpdatePlaceNoteRequest(
        @Nullable @Size(max = MAX_PERSONAL_NOTE_LENGTH) String personalNote) {

    public static final int MAX_PERSONAL_NOTE_LENGTH = 2000;
}
