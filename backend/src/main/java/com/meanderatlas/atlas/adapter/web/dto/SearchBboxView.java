package com.meanderatlas.atlas.adapter.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record SearchBboxView(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double minLng,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double minLat,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double maxLng,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double maxLat) {}
