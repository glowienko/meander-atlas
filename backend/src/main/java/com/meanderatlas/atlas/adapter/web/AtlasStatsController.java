package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.adapter.web.dto.AtlasStatsView;
import com.meanderatlas.atlas.application.GetAtlasStats;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/atlas/stats")
class AtlasStatsController {

    private final GetAtlasStats getAtlasStats;

    AtlasStatsController(GetAtlasStats getAtlasStats) {
        this.getAtlasStats = getAtlasStats;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    AtlasStatsView stats() {
        return AtlasWebMapper.toStatsView(getAtlasStats.execute());
    }
}
