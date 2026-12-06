package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.RegionDossierView;
import com.meanderatlas.atlas.RegionFilterQuery;
import com.meanderatlas.atlas.RegionScope;
import com.meanderatlas.atlas.RegionSummaryView;
import com.meanderatlas.atlas.application.GetRegionDossier;
import com.meanderatlas.atlas.application.GetRegionSummaries;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.PlaceCategory;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/atlas/regions")
class AtlasRegionsController {

    private final GetRegionSummaries getRegionSummaries;
    private final GetRegionDossier getRegionDossier;

    AtlasRegionsController(
            GetRegionSummaries getRegionSummaries, GetRegionDossier getRegionDossier) {
        this.getRegionSummaries = getRegionSummaries;
        this.getRegionDossier = getRegionDossier;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    List<RegionSummaryView> regions(
            @RequestParam(defaultValue = "COUNTRY") RegionScope level,
            @RequestParam(required = false) @Nullable String countryCode,
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(required = false) @Nullable DerivedRole derivedRole,
            @RequestParam(name = "category", required = false)
                    @Nullable List<PlaceCategory> categories,
            @RequestParam(name = "list", required = false) @Nullable List<String> lists) {
        return getRegionSummaries.execute(
                level,
                countryCode,
                new RegionFilterQuery(
                        q,
                        derivedRole,
                        categories == null ? List.of() : categories,
                        lists == null ? List.of() : lists));
    }

    @GetMapping(value = "/{level}/{code}", produces = MediaType.APPLICATION_JSON_VALUE)
    RegionDossierView regionDossier(@PathVariable RegionScope level, @PathVariable String code) {
        return getRegionDossier.execute(level, code);
    }
}
