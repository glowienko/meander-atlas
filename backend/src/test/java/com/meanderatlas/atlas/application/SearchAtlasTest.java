package com.meanderatlas.atlas.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.atlas.SearchKind;
import com.meanderatlas.atlas.SearchResultView;
import com.meanderatlas.atlas.UnifiedSearchResponse;
import com.meanderatlas.atlas.domain.RegionLevel;
import com.meanderatlas.atlas.domain.places.BoundingBox;
import com.meanderatlas.atlas.domain.search.CityMatch;
import com.meanderatlas.atlas.domain.search.PlaceMatch;
import com.meanderatlas.atlas.domain.search.RegionMatch;
import com.meanderatlas.atlas.domain.search.UnifiedSearchRepository;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.UserId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SearchAtlasTest {

    private static final UserId USER_ID = UserId.fromString("00000000-0000-0000-0000-000000000001");

    @Test
    void returnsEmptyForBlankOrNullOrSingleCharQueries() {
        FakeSearchRepository searchRepository = new FakeSearchRepository();
        SearchAtlas useCase = new SearchAtlas(searchRepository, () -> USER_ID);

        assertThat(useCase.execute(null, 20).results()).isEmpty();
        assertThat(useCase.execute("   ", 20).results()).isEmpty();
        assertThat(useCase.execute("k", 20).results()).isEmpty();
        assertThat(useCase.execute(" k ", 20).results()).isEmpty();
        assertThat(searchRepository.queries).isZero();
    }

    @Test
    void clampsNonPositiveLimitToDefaultAndCapsAtFifty() {
        FakeSearchRepository searchRepository = new FakeSearchRepository();
        searchRepository.cities.add(cityMatch("Kraków", 779115, true));
        SearchAtlas useCase = new SearchAtlas(searchRepository, () -> USER_ID);

        useCase.execute("krak", 0);
        assertThat(searchRepository.lastMaxResults).isEqualTo(SearchAtlas.DEFAULT_LIMIT);

        useCase.execute("krak", -3);
        assertThat(searchRepository.lastMaxResults).isEqualTo(SearchAtlas.DEFAULT_LIMIT);

        useCase.execute("krak", 500);
        assertThat(searchRepository.lastMaxResults).isEqualTo(SearchAtlas.MAX_LIMIT);
    }

    @Test
    void ordersSavedPlacesThenCitiesByPrefixThenPopulationThenRegionsThenCountries() {
        FakeSearchRepository searchRepository = new FakeSearchRepository();
        searchRepository.places.add(placeMatch("Krakow Flat", false, 0.42));
        searchRepository.cities.add(cityMatch("Kraków", 779115, true));
        searchRepository.cities.add(cityMatch("Krakovia", 9_000_000, false));
        searchRepository.cities.add(cityMatch("Kraki", 1000, false));
        searchRepository.admin1Regions.add(regionMatch("PL-12", "Małopolskie", "Poland", false));
        searchRepository.countries.add(regionMatch("PL", "Poland", "PL", true));
        SearchAtlas useCase = new SearchAtlas(searchRepository, () -> USER_ID);

        UnifiedSearchResponse response = useCase.execute("krak", 20);

        assertThat(response.results())
                .extracting(SearchResultView::kind)
                .containsExactly(
                        SearchKind.PLACE,
                        SearchKind.CITY,
                        SearchKind.CITY,
                        SearchKind.CITY,
                        SearchKind.ADMIN1,
                        SearchKind.COUNTRY);
        assertThat(response.results())
                .extracting(SearchResultView::label)
                .containsExactly(
                        "Krakow Flat", "Kraków", "Krakovia", "Kraki", "Małopolskie", "Poland");
    }

    @Test
    void mapsKindSpecificZoomSublabelAndBboxFields() {
        FakeSearchRepository searchRepository = new FakeSearchRepository();
        searchRepository.places.add(placeMatch("Paris Boutique", true, 1.0));
        searchRepository.cities.add(cityMatch("Paris", 2138551, true));
        searchRepository.admin1Regions.add(regionMatch("FR-IDF", "Île-de-France", "France", true));
        SearchAtlas useCase = new SearchAtlas(searchRepository, () -> USER_ID);

        UnifiedSearchResponse response = useCase.execute("paris", 20);

        SearchResultView place = response.results().getFirst();
        assertThat(place.zoom()).isEqualTo(SearchAtlas.PLACE_ZOOM);
        assertThat(place.bbox()).isNull();
        assertThat(place.id()).isEqualTo("11111111-1111-1111-1111-111111111111");

        SearchResultView city = response.results().get(1);
        assertThat(city.kind()).isEqualTo(SearchKind.CITY);
        assertThat(city.zoom()).isEqualTo(SearchAtlas.CITY_ZOOM);
        assertThat(city.sublabel()).isEqualTo("FR");

        SearchResultView region = response.results().get(2);
        assertThat(region.zoom()).isNull();
        assertThat(region.bbox()).isNotNull();
        assertThat(region.bbox().minLng()).isEqualTo(2.0);
    }

    @Test
    void truncatesToRequestedLimitAcrossKinds() {
        FakeSearchRepository searchRepository = new FakeSearchRepository();
        searchRepository.places.add(placeMatch("Paris Boutique", true, 1.0));
        searchRepository.cities.add(cityMatch("Paris", 2138551, true));
        searchRepository.cities.add(cityMatch("Pariston", 100, false));
        searchRepository.countries.add(regionMatch("PL", "Poland", "PL", false));
        SearchAtlas useCase = new SearchAtlas(searchRepository, () -> USER_ID);

        UnifiedSearchResponse response = useCase.execute("paris", 2);

        assertThat(response.results()).hasSize(2);
        assertThat(response.results())
                .extracting(SearchResultView::kind)
                .containsExactly(SearchKind.PLACE, SearchKind.CITY);
    }

    @Test
    void balancesSlotsAcrossAllKindsSoPlacesAndCitiesNeverStarveRegionsOrCountries() {
        FakeSearchRepository searchRepository = new FakeSearchRepository();
        for (int index = 0; index < 15; index++) {
            searchRepository.places.add(placeMatch("Poland Place " + index, true, 1.0));
            searchRepository.cities.add(cityMatch("Poland City " + index, 500_000 - index, false));
        }
        searchRepository.admin1Regions.add(regionMatch("PL-12", "Małopolskie", "Poland", false));
        searchRepository.countries.add(regionMatch("PL", "Poland", "PL", true));
        SearchAtlas useCase = new SearchAtlas(searchRepository, () -> USER_ID);

        UnifiedSearchResponse response = useCase.execute("Poland", 20);

        assertThat(response.results()).hasSize(20);
        assertThat(response.results())
                .extracting(SearchResultView::kind)
                .contains(SearchKind.PLACE, SearchKind.CITY, SearchKind.ADMIN1, SearchKind.COUNTRY);
        assertThat(
                        response.results().stream()
                                .filter(r -> r.kind() == SearchKind.COUNTRY)
                                .map(SearchResultView::label))
                .containsExactly("Poland");
    }

    @Test
    void passesNormalizedQueryAndCurrentUserToRepository() {
        FakeSearchRepository searchRepository = new FakeSearchRepository();
        searchRepository.cities.add(cityMatch("Kraków", 779115, true));
        SearchAtlas useCase = new SearchAtlas(searchRepository, () -> USER_ID);

        UnifiedSearchResponse response = useCase.execute("  Kraków  ", 20);

        assertThat(response.results()).hasSize(1);
        assertThat(searchRepository.lastQuery).isEqualTo("Kraków");
        assertThat(searchRepository.lastUserId).isEqualTo(USER_ID);
    }

    private static PlaceMatch placeMatch(String label, boolean prefixMatch, double score) {
        return new PlaceMatch(
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                label,
                "Krakow",
                new GeoPoint(50.05, 19.93),
                prefixMatch,
                score);
    }

    private static CityMatch cityMatch(String name, int population, boolean prefixMatch) {
        return new CityMatch(
                3094802, name, "FR", new GeoPoint(48.85, 2.35), population, prefixMatch, 0.5);
    }

    private static RegionMatch regionMatch(
            String code, String name, String sublabel, boolean prefixMatch) {
        return new RegionMatch(
                code,
                name,
                sublabel,
                new GeoPoint(52.0, 19.0),
                new BoundingBox(2.0, 48.0, 24.0, 55.0),
                prefixMatch,
                0.5);
    }

    private static final class FakeSearchRepository implements UnifiedSearchRepository {

        private final List<PlaceMatch> places = new ArrayList<>();
        private final List<CityMatch> cities = new ArrayList<>();
        private final List<RegionMatch> admin1Regions = new ArrayList<>();
        private final List<RegionMatch> countries = new ArrayList<>();

        private int queries;
        private String lastQuery = "";
        private int lastMaxResults;
        private UserId lastUserId = USER_ID;

        @Override
        public List<PlaceMatch> searchPlaces(UserId userId, String query, int maxResults) {
            queries++;
            lastUserId = userId;
            lastQuery = query;
            lastMaxResults = maxResults;
            return List.copyOf(places);
        }

        @Override
        public List<CityMatch> searchCities(String query, int maxResults) {
            queries++;
            lastQuery = query;
            lastMaxResults = maxResults;
            return List.copyOf(cities);
        }

        @Override
        public List<RegionMatch> searchRegions(RegionLevel level, String query, int maxResults) {
            queries++;
            lastQuery = query;
            lastMaxResults = maxResults;
            return List.copyOf(level == RegionLevel.ADMIN1 ? admin1Regions : countries);
        }
    }
}
