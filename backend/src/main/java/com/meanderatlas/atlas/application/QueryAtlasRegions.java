package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.AtlasPlaceView;
import com.meanderatlas.atlas.RegionDossierView;
import com.meanderatlas.atlas.RegionFilterQuery;
import com.meanderatlas.atlas.RegionScope;
import com.meanderatlas.atlas.RegionSummaryView;
import com.meanderatlas.atlas.domain.RegionCodeNormalizer;
import com.meanderatlas.atlas.domain.RegionLevel;
import com.meanderatlas.atlas.domain.boundaries.RegionBoundaryRepository;
import com.meanderatlas.atlas.domain.places.PlaceQueryFilter;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.atlas.domain.stats.AtlasStatsRepository;
import com.meanderatlas.atlas.domain.stats.RegionSummary;
import com.meanderatlas.atlas.domain.stats.RegionSummaryFilter;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QueryAtlasRegions {

    private static final int MIN_ZOOM = 0;
    private static final int MAX_ZOOM = 14;

    private final AtlasStatsRepository statsRepository;
    private final PlaceRepository placeRepository;
    private final RegionBoundaryRepository regionBoundaryRepository;
    private final CurrentUserProvider currentUserProvider;

    public QueryAtlasRegions(
            AtlasStatsRepository statsRepository,
            PlaceRepository placeRepository,
            RegionBoundaryRepository regionBoundaryRepository,
            CurrentUserProvider currentUserProvider) {
        this.statsRepository = statsRepository;
        this.placeRepository = placeRepository;
        this.regionBoundaryRepository = regionBoundaryRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional(readOnly = true)
    public List<RegionSummaryView> summaries(
            RegionScope scope, @Nullable String countryCode, RegionFilterQuery query) {
        Objects.requireNonNull(scope, "scope must not be null");
        Objects.requireNonNull(query, "query must not be null");
        RegionSummaryFilter filter = AtlasViewMapper.toRegionSummaryFilter(query);
        return statsRepository
                .findRegionSummaries(
                        currentUserProvider.currentUserId(),
                        AtlasViewMapper.toRegionLevel(scope),
                        RegionCodeNormalizer.normalizeCountryCode(countryCode),
                        filter)
                .stream()
                .map(AtlasViewMapper::toRegionSummaryView)
                .toList();
    }

    @Transactional(readOnly = true)
    public RegionDossierView dossier(RegionScope scope, String code) {
        Objects.requireNonNull(scope, "scope must not be null");
        String normalizedCode =
                RegionCodeNormalizer.normalizeCountryCode(
                        Objects.requireNonNull(code, "code must not be null"));
        if (normalizedCode == null) {
            throw new IllegalArgumentException("Region code must not be blank");
        }
        UserId userId = currentUserProvider.currentUserId();
        RegionLevel level = AtlasViewMapper.toRegionLevel(scope);
        RegionSummary summary =
                statsRepository
                        .findRegionSummary(userId, level, normalizedCode)
                        .orElseThrow(() ->
                                new NoSuchElementException(
                                        "Region not found: " + level + " " + normalizedCode));

        List<RegionSummaryView> childRegions =
                scope == RegionScope.COUNTRY
                        ? statsRepository
                                .findRegionSummaries(
                                        userId,
                                        RegionLevel.ADMIN1,
                                        summary.countryCode(),
                                        RegionSummaryFilter.empty())
                                .stream()
                                .map(AtlasViewMapper::toRegionSummaryView)
                                .toList()
                        : List.of();
        PlaceQueryFilter placeFilter =
                scope == RegionScope.COUNTRY
                        ? PlaceQueryFilter.forCountry(summary.countryCode())
                        : PlaceQueryFilter.forAdmin1(summary.id());
        List<AtlasPlaceView> places =
                placeRepository.findPlaces(userId, placeFilter).stream()
                        .map(AtlasViewMapper::toPlaceView)
                        .toList();
        return new RegionDossierView(
                AtlasViewMapper.toRegionSummaryView(summary), childRegions, places);
    }

    public byte[] mvtTile(RegionScope scope, int z, int x, int y, @Nullable String countryCode) {
        Objects.requireNonNull(scope, "scope must not be null");
        if (z < MIN_ZOOM || z > MAX_ZOOM) {
            throw new IllegalArgumentException("Tile zoom z must be between 0 and 14");
        }
        int gridSize = 1 << z;
        if (x < 0 || x >= gridSize || y < 0 || y >= gridSize) {
            throw new IllegalArgumentException(
                    "Tile x/y out of bounds for zoom " + z + ": " + x + "," + y);
        }
        String normalizedCountryCode = RegionCodeNormalizer.normalizeCountryCode(countryCode);
        RegionLevel level =
                switch (scope) {
                    case COUNTRY -> RegionLevel.COUNTRY;
                    case ADMIN1 -> RegionLevel.ADMIN1;
                };
        return regionBoundaryRepository.fetchRegionMvtTile(level, z, x, y, normalizedCountryCode);
    }
}
