package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.adapter.web.dto.BoundarySeedResultView;
import com.meanderatlas.atlas.adapter.web.dto.RegionScope;
import com.meanderatlas.atlas.application.QueryAtlasRegions;
import com.meanderatlas.atlas.application.SeedRegionBoundaries;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/atlas")
class AtlasBoundariesController {

    private static final MediaType MVT_MEDIA_TYPE =
            MediaType.parseMediaType("application/vnd.mapbox-vector-tile");
    private static final Duration TILE_CACHE_DURATION = Duration.ofHours(1);

    private final SeedRegionBoundaries seedRegionBoundaries;
    private final QueryAtlasRegions queryAtlasRegions;

    AtlasBoundariesController(
            SeedRegionBoundaries seedRegionBoundaries, QueryAtlasRegions queryAtlasRegions) {
        this.seedRegionBoundaries = seedRegionBoundaries;
        this.queryAtlasRegions = queryAtlasRegions;
    }

    @PostMapping(value = "/boundaries/seed", produces = MediaType.APPLICATION_JSON_VALUE)
    BoundarySeedResultView seedBoundaries(@RequestParam(defaultValue = "false") boolean force) {
        SeedRegionBoundaries.Result result = seedRegionBoundaries.execute(force);
        return new BoundarySeedResultView(
                result.countriesUpserted(),
                result.admin1Upserted(),
                result.placesTagged(),
                result.skipped());
    }

    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "Mapbox Vector Tile payload",
                content =
                        @Content(
                                mediaType = "application/vnd.mapbox-vector-tile",
                                schema = @Schema(type = "string", format = "binary"))),
        @ApiResponse(
                responseCode = "204",
                description = "No features in requested tile",
                content = @Content),
        @ApiResponse(
                responseCode = "400",
                description = "Invalid tile zoom or coordinates",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(
            value = "/tiles/regions/{level}/{z}/{x}/{y}.mvt",
            produces = "application/vnd.mapbox-vector-tile")
    ResponseEntity<byte[]> regionTile(
            @PathVariable RegionScope level,
            @PathVariable int z,
            @PathVariable int x,
            @PathVariable int y,
            @RequestParam(required = false) @Nullable String countryCode) {
        byte[] tile =
                queryAtlasRegions.mvtTile(
                        AtlasWebMapper.toRegionLevel(level), z, x, y, countryCode);
        if (tile.length == 0) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok()
                .contentType(MVT_MEDIA_TYPE)
                .cacheControl(CacheControl.maxAge(TILE_CACHE_DURATION).cachePublic())
                .body(tile);
    }
}
