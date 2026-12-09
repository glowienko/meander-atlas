package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.adapter.web.dto.UnifiedSearchResponse;
import com.meanderatlas.atlas.application.SearchAtlas;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/atlas")
class AtlasSearchController {

    private final SearchAtlas searchAtlas;

    AtlasSearchController(SearchAtlas searchAtlas) {
        this.searchAtlas = searchAtlas;
    }

    @GetMapping(value = "/search", produces = MediaType.APPLICATION_JSON_VALUE)
    UnifiedSearchResponse search(
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(defaultValue = "20") int limit) {
        return AtlasWebMapper.toSearchResponse(searchAtlas.execute(q, limit));
    }
}
