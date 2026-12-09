package com.meanderatlas.atlas.adapter.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record PlaceNoteStateView(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID placeId,
        @Nullable String personalNote) {}
