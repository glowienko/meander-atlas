package com.meanderatlas.atlas.adapter.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

public record ListPreferenceView(
        @NotNull String listName,
        @Nullable String colorHex,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hidden) {}
