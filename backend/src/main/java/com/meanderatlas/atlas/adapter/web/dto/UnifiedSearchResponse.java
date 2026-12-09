package com.meanderatlas.atlas.adapter.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record UnifiedSearchResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<SearchResultView> results) {

    public UnifiedSearchResponse {
        results = List.copyOf(results);
    }

    public static UnifiedSearchResponse empty() {
        return new UnifiedSearchResponse(List.of());
    }
}
