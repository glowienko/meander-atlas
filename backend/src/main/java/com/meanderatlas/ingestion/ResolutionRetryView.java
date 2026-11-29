package com.meanderatlas.ingestion;

import io.swagger.v3.oas.annotations.media.Schema;

public record ResolutionRetryView(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int requeuedJobCount) {}
