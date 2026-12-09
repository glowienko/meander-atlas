package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.adapter.web.dto.RegionDossierView;
import com.meanderatlas.atlas.adapter.web.dto.RegionFilterQuery;
import com.meanderatlas.atlas.adapter.web.dto.RegionScope;
import com.meanderatlas.atlas.adapter.web.dto.RegionSummaryView;
import com.meanderatlas.atlas.application.QueryAtlasRegions;
import com.meanderatlas.atlas.domain.stats.RegionSummaryFilter;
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

    private final QueryAtlasRegions queryAtlasRegions;

    AtlasRegionsController(QueryAtlasRegions queryAtlasRegions) {
        this.queryAtlasRegions = queryAtlasRegions;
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
        RegionFilterQuery query =
                new RegionFilterQuery(
                        q,
                        derivedRole,
                        categories == null ? List.of() : categories,
                        lists == null ? List.of() : lists);
        RegionSummaryFilter filter =
                new RegionSummaryFilter(
                        query.q(), query.derivedRole(), query.categories(), query.lists());
        return queryAtlasRegions
                .summaries(AtlasWebMapper.toRegionLevel(level), countryCode, filter)
                .stream()
                .map(AtlasWebMapper::toRegionSummaryView)
                .toList();
    }

    @GetMapping(value = "/{level}/{code}", produces = MediaType.APPLICATION_JSON_VALUE)
    RegionDossierView regionDossier(@PathVariable RegionScope level, @PathVariable String code) {
        return AtlasWebMapper.toRegionDossierView(
                queryAtlasRegions.dossier(AtlasWebMapper.toRegionLevel(level), code));
    }
}
