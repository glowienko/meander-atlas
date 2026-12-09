package com.meanderatlas.atlas.adapter.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

public record SearchResultView(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) SearchKind kind,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
        @Nullable String sublabel,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double lat,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double lng,
        @Nullable Integer zoom,
        @Nullable SearchBboxView bbox,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double score) {}
