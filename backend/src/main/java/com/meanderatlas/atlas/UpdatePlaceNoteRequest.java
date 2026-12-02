package com.meanderatlas.atlas;

import org.jspecify.annotations.Nullable;

public record UpdatePlaceNoteRequest(@Nullable String personalNote) {

    public static final int MAX_PERSONAL_NOTE_LENGTH = 2000;
}
