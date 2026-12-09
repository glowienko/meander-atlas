package com.meanderatlas.atlas.adapter.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record EarthLandCoverageView(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double countryVisitedAreaKm2,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double admin1VisitedAreaKm2,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double earthLandAreaKm2,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double countryVisitedRatio,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double admin1VisitedRatio) {}
