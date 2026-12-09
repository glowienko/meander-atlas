package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.domain.RegionLevel;
import com.meanderatlas.atlas.domain.search.CityMatch;
import com.meanderatlas.atlas.domain.search.MatchScoring;
import com.meanderatlas.atlas.domain.search.PlaceMatch;
import com.meanderatlas.atlas.domain.search.RegionMatch;
import com.meanderatlas.atlas.domain.search.UnifiedSearchRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.UserId;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SearchAtlas {

    static final int MIN_QUERY_LENGTH = 2;
    static final int DEFAULT_LIMIT = 20;
    static final int MAX_LIMIT = 50;
    static final int CITY_ZOOM = 10;
    static final int PLACE_ZOOM = 14;

    private static final int PLACE_KIND_RANK = 0;
    private static final int CITY_KIND_RANK = 1;
    private static final int ADMIN1_KIND_RANK = 2;
    private static final int COUNTRY_KIND_RANK = 3;

    private static final Comparator<RankedResult> RESULT_ORDER =
            Comparator.comparingInt(RankedResult::kindRank)
                    .thenComparing(RankedResult::prefixMatch, Comparator.reverseOrder())
                    .thenComparing(RankedResult::population, Comparator.reverseOrder())
                    .thenComparing(RankedResult::score, Comparator.reverseOrder())
                    .thenComparing(RankedResult::label, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(RankedResult::id);

    private final UnifiedSearchRepository searchRepository;
    private final CurrentUserProvider currentUserProvider;

    public SearchAtlas(
            UnifiedSearchRepository searchRepository, CurrentUserProvider currentUserProvider) {
        this.searchRepository = searchRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional(readOnly = true)
    public List<SearchResult> execute(@Nullable String query, int limit) {
        String normalized = normalizedQuery(query);
        if (normalized.length() < MIN_QUERY_LENGTH) {
            return List.of();
        }
        int boundedLimit = clampLimit(limit);
        UserId userId = currentUserProvider.currentUserId();
        searchRepository.prepareSearch();
        return rankedResults(normalized, boundedLimit, userId);
    }

    static String normalizedQuery(@Nullable String query) {
        return query == null ? "" : query.trim();
    }

    static int clampLimit(int limit) {
        if (limit < 1) {
            return DEFAULT_LIMIT;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    private List<SearchResult> rankedResults(String query, int limit, UserId userId) {
        List<List<RankedResult>> buckets =
                List.of(
                        placeResults(userId, query, limit).sorted(RESULT_ORDER).toList(),
                        cityResults(query, limit).sorted(RESULT_ORDER).toList(),
                        regionResults(RegionLevel.ADMIN1, query, limit)
                                .sorted(RESULT_ORDER)
                                .toList(),
                        regionResults(RegionLevel.COUNTRY, query, limit)
                                .sorted(RESULT_ORDER)
                                .toList());
        int maxBucketSize = buckets.stream().mapToInt(List::size).max().orElse(0);
        return IntStream.range(0, maxBucketSize)
                .boxed()
                .flatMap(round ->
                        buckets.stream()
                                .filter(bucket -> round < bucket.size())
                                .map(bucket -> bucket.get(round)))
                .limit(limit)
                .sorted(RESULT_ORDER)
                .map(RankedResult::result)
                .toList();
    }

    private Stream<RankedResult> placeResults(UserId userId, String query, int limit) {
        return searchRepository.searchPlaces(userId, query, limit).stream()
                .map(match ->
                        ranked(PLACE_KIND_RANK, match, placeResult(match), match.id().toString()));
    }

    private Stream<RankedResult> cityResults(String query, int limit) {
        return searchRepository.searchCities(query, limit).stream()
                .map(match ->
                        ranked(
                                CITY_KIND_RANK,
                                match,
                                cityResult(match),
                                Long.toString(match.geonameId())));
    }

    private Stream<RankedResult> regionResults(RegionLevel level, String query, int limit) {
        return searchRepository.searchRegions(level, query, limit).stream()
                .map(match ->
                        ranked(
                                level == RegionLevel.ADMIN1 ? ADMIN1_KIND_RANK : COUNTRY_KIND_RANK,
                                match,
                                regionResult(level, match),
                                match.code()));
    }

    private static RankedResult ranked(
            int kindRank, MatchScoring scoring, SearchResult result, String id) {
        return new RankedResult(
                kindRank,
                scoring.prefixMatch(),
                scoring.population(),
                scoring.score(),
                result.label(),
                id,
                result);
    }

    private static SearchResult placeResult(PlaceMatch match) {
        return new SearchResult(
                ResultKind.PLACE,
                match.id().toString(),
                match.label(),
                match.sublabel(),
                match.location().latitude(),
                match.location().longitude(),
                PLACE_ZOOM,
                null,
                match.score());
    }

    private static SearchResult cityResult(CityMatch match) {
        return new SearchResult(
                ResultKind.CITY,
                Long.toString(match.geonameId()),
                match.name(),
                match.countryCode(),
                match.location().latitude(),
                match.location().longitude(),
                CITY_ZOOM,
                null,
                match.score());
    }

    private static SearchResult regionResult(RegionLevel level, RegionMatch match) {
        return new SearchResult(
                level == RegionLevel.ADMIN1 ? ResultKind.ADMIN1 : ResultKind.COUNTRY,
                match.code(),
                match.name(),
                match.sublabel(),
                match.centroid().latitude(),
                match.centroid().longitude(),
                null,
                new SearchBounds(
                        match.bounds().minLng(),
                        match.bounds().minLat(),
                        match.bounds().maxLng(),
                        match.bounds().maxLat()),
                match.score());
    }

    public enum ResultKind {
        PLACE,
        CITY,
        ADMIN1,
        COUNTRY
    }

    public record SearchBounds(double minLng, double minLat, double maxLng, double maxLat) {}

    public record SearchResult(
            ResultKind kind,
            String id,
            String label,
            @Nullable String sublabel,
            double lat,
            double lng,
            @Nullable Integer zoom,
            @Nullable SearchBounds bbox,
            double score) {}

    private record RankedResult(
            int kindRank,
            boolean prefixMatch,
            int population,
            double score,
            String label,
            String id,
            SearchResult result) {}
}
