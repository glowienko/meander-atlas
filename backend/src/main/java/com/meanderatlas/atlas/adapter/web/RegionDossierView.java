package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.AtlasPlaceView;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record RegionDossierView(
        @NotNull RegionSummaryView region,
        @NotNull List<RegionSummaryView> childRegions,
        @NotNull List<AtlasPlaceView> places) {}
