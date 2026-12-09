package com.meanderatlas.atlas.adapter.web.dto;

import com.meanderatlas.shared.PlaceCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record SubcategoryStatView(
        @NotNull String subcategory,
        @NotNull PlaceCategory category,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int totalCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int visitedCount) {}
