package com.meanderatlas.atlas.adapter.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record RestoreVisitStatesResultView(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int restoredCount) {}
