package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.AtlasPlaceView;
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
    public List<RegionSummary> summaries(
            RegionLevel level, @Nullable String countryCode, RegionSummaryFilter filter) {
        Objects.requireNonNull(level, "level must not be null");
        Objects.requireNonNull(filter, "filter must not be null");
        return statsRepository.findRegionSummaries(
                currentUserProvider.currentUserId(),
                level,
                RegionCodeNormalizer.normalizeCountryCode(countryCode),
                filter);
    }

    @Transactional(readOnly = true)
    public RegionDossier dossier(RegionLevel level, String code) {
        Objects.requireNonNull(level, "level must not be null");
        String normalizedCode =
                RegionCodeNormalizer.normalizeCountryCode(
                        Objects.requireNonNull(code, "code must not be null"));
        if (normalizedCode == null) {
            throw new IllegalArgumentException("Region code must not be blank");
        }
        UserId userId = currentUserProvider.currentUserId();
        RegionSummary summary =
                statsRepository
                        .findRegionSummary(userId, level, normalizedCode)
                        .orElseThrow(() ->
                                new NoSuchElementException(
                                        "Region not found: " + level + " " + normalizedCode));

        List<RegionSummary> childRegions =
                level == RegionLevel.COUNTRY
                        ? statsRepository.findRegionSummaries(
                                userId,
                                RegionLevel.ADMIN1,
                                summary.countryCode(),
                                RegionSummaryFilter.empty())
                        : List.of();
        PlaceQueryFilter placeFilter =
                level == RegionLevel.COUNTRY
                        ? PlaceQueryFilter.forCountry(summary.countryCode())
                        : PlaceQueryFilter.forAdmin1(summary.id());
        List<AtlasPlaceView> places =
                placeRepository.findPlaces(userId, placeFilter).stream()
                        .map(AtlasViewMapper::toPlaceView)
                        .toList();
        return new RegionDossier(summary, childRegions, places);
    }

    public byte[] mvtTile(RegionLevel level, int z, int x, int y, @Nullable String countryCode) {
        Objects.requireNonNull(level, "level must not be null");
        if (level == RegionLevel.CITY) {
            throw new IllegalArgumentException("CITY level is not supported for MVT tiles");
        }
        if (z < MIN_ZOOM || z > MAX_ZOOM) {
            throw new IllegalArgumentException("Tile zoom z must be between 0 and 14");
        }
        int gridSize = 1 << z;
        if (x < 0 || x >= gridSize || y < 0 || y >= gridSize) {
            throw new IllegalArgumentException(
                    "Tile x/y out of bounds for zoom " + z + ": " + x + "," + y);
        }
        String normalizedCountryCode = RegionCodeNormalizer.normalizeCountryCode(countryCode);
        return regionBoundaryRepository.fetchRegionMvtTile(level, z, x, y, normalizedCountryCode);
    }

    public record RegionDossier(
            RegionSummary region, List<RegionSummary> childRegions, List<AtlasPlaceView> places) {

        public RegionDossier {
            childRegions = List.copyOf(childRegions);
            places = List.copyOf(places);
        }
    }
}
