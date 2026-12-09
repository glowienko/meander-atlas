package com.meanderatlas.atlas.adapter.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record CountryStatView(
        @NotNull String countryCode,
        @NotNull String countryName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int totalPlaces,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int visitedPlaces) {}
