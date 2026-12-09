package com.meanderatlas.atlas.adapter.web.dto;

import com.meanderatlas.shared.ListKind;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

public record ListFacetView(
        @NotNull String listName,
        @NotNull ListKind listKind,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int placeCount,
        @Nullable String colorHex,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hidden) {}
