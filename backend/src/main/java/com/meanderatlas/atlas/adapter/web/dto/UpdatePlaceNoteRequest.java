package com.meanderatlas.atlas.adapter.web.dto;

import com.meanderatlas.atlas.application.EditAtlasPlace;
import org.jspecify.annotations.Nullable;

public record UpdatePlaceNoteRequest(@Nullable String personalNote) {

    public static final int MAX_PERSONAL_NOTE_LENGTH = EditAtlasPlace.MAX_PERSONAL_NOTE_LENGTH;
}
