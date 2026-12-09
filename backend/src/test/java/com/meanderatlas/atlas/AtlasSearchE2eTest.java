package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.TestEnvironment;
import com.meanderatlas.atlas.adapter.web.dto.BoundarySeedResultView;
import com.meanderatlas.atlas.adapter.web.dto.SearchKind;
import com.meanderatlas.atlas.adapter.web.dto.SearchResultView;
import com.meanderatlas.atlas.adapter.web.dto.UnifiedSearchResponse;
import com.meanderatlas.atlas.application.SeedCities;
import com.meanderatlas.atlas.domain.boundaries.BoundaryTestData;
import com.meanderatlas.atlas.domain.cities.CityTestData;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AtlasSearchE2eTest implements PostgisContainer {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_USER_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000002");

    @TempDir static Path boundariesDir;

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;
    @Autowired private SeedCities seedCities;

    @DynamicPropertySource
    static void registerSearchProperties(DynamicPropertyRegistry registry) {
        registry.add("app.boundaries-dir", () -> boundariesDir.toString());
        registry.add("app.boundaries-auto-seed", () -> "false");
        registry.add(
                "app.cities-file",
                () -> boundariesDir.resolve(CityTestData.CITIES_FILE_NAME).toString());
        registry.add("app.cities-auto-seed", () -> "false");
    }

    @BeforeAll
    static void writeSeedFiles() throws IOException {
        BoundaryTestData.writeSearchAtlasBoundaries(boundariesDir);
        CityTestData.writeCitiesTsv(boundariesDir);
    }

    @BeforeEach
    @AfterEach
    void cleanupState() {
        jdbc.update(
                "DELETE FROM places WHERE user_id IN (:userId, :otherUserId)",
                Map.of("userId", USER_ID, "otherUserId", OTHER_USER_ID));
        jdbc.update("DELETE FROM region_boundaries", Map.of());
        jdbc.update("DELETE FROM cities", Map.of());
    }

    @Test
    void seedsCitiesServesUnifiedSearchAndRanksKindsDeterministically() {
        insertPlace(USER_ID, "Wawel Royal Castle", "Krakow", 19.9354, 50.0540);
        insertPlace(USER_ID, "Paris Boutique", "Paris", 19.9354, 50.0540);
        insertPlace(OTHER_USER_ID, "Paris Other User", "Paris", 19.9354, 50.0540);

        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        seedBoundaries(client);
        seedCities.execute();
        seedCities.execute();

        Long cityCount = jdbc.queryForObject("SELECT COUNT(*) FROM cities", Map.of(), Long.class);
        assertThat(cityCount).isEqualTo(6);

        ResponseEntity<UnifiedSearchResponse> paris =
                client.get()
                        .uri("/api/v1/atlas/search?q=Paris")
                        .retrieve()
                        .toEntity(UnifiedSearchResponse.class);
        assertThat(paris.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(paris.getBody()).isNotNull();
        List<SearchResultView> parisResults = paris.getBody().results();
        assertThat(parisResults)
                .extracting(SearchResultView::kind)
                .containsExactly(SearchKind.PLACE, SearchKind.CITY, SearchKind.CITY);
        assertThat(parisResults)
                .extracting(SearchResultView::label)
                .containsExactly("Paris Boutique", "Paris", "Paris");
        assertThat(parisResults.get(1).sublabel()).isEqualTo("FR");
        assertThat(parisResults.get(2).sublabel()).isEqualTo("US");
        assertThat(parisResults.get(1).id()).isEqualTo("2988507");
        assertThat(parisResults.get(0).zoom()).isEqualTo(14);
        assertThat(parisResults.get(1).zoom()).isEqualTo(10);

        ResponseEntity<UnifiedSearchResponse> sar =
                client.get()
                        .uri("/api/v1/atlas/search?q=Sar")
                        .retrieve()
                        .toEntity(UnifiedSearchResponse.class);
        assertThat(sar.getBody()).isNotNull();
        List<SearchResultView> sarResults = sar.getBody().results();
        List<String> sarLabels = sarResults.stream().map(SearchResultView::label).toList();
        assertThat(sarLabels.getFirst()).isEqualTo("Samarkand");
        assertThat(sarLabels).contains("Sardinia");
        assertThat(sarLabels.indexOf("Samarkand")).isLessThan(sarLabels.indexOf("Sardinia"));

        ResponseEntity<UnifiedSearchResponse> malopolskie =
                client.get()
                        .uri(builder ->
                                builder.path("/api/v1/atlas/search").queryParam("q", "Mał").build())
                        .retrieve()
                        .toEntity(UnifiedSearchResponse.class);
        assertThat(malopolskie.getBody()).isNotNull();
        List<SearchResultView> regionResults = malopolskie.getBody().results();
        assertThat(regionResults).isNotEmpty();
        assertThat(regionResults.getFirst().kind()).isEqualTo(SearchKind.ADMIN1);
        assertThat(regionResults.getFirst().label()).isEqualTo("Małopolskie");
        assertThat(regionResults.getFirst().sublabel()).isEqualTo("Poland");
        assertThat(regionResults.getFirst().zoom()).isNull();
        assertThat(regionResults.getFirst().bbox()).isNotNull();
        assertThat(regionResults.getFirst().bbox().minLng()).isGreaterThan(18.0);

        ResponseEntity<UnifiedSearchResponse> poland =
                client.get()
                        .uri("/api/v1/atlas/search?q=Poland")
                        .retrieve()
                        .toEntity(UnifiedSearchResponse.class);
        assertThat(poland.getBody()).isNotNull();
        List<SearchResultView> countryResults = poland.getBody().results();
        assertThat(countryResults).isNotEmpty();
        assertThat(countryResults.getFirst().kind()).isEqualTo(SearchKind.COUNTRY);
        assertThat(countryResults.getFirst().id()).isEqualTo("PL");
        assertThat(countryResults.getFirst().sublabel()).isEqualTo("PL");

        ResponseEntity<UnifiedSearchResponse> shortQuery =
                client.get()
                        .uri("/api/v1/atlas/search?q=k")
                        .retrieve()
                        .toEntity(UnifiedSearchResponse.class);
        assertThat(shortQuery.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(shortQuery.getBody()).isNotNull();
        assertThat(shortQuery.getBody().results()).isEmpty();

        ResponseEntity<UnifiedSearchResponse> limited =
                client.get()
                        .uri("/api/v1/atlas/search?q=Paris&limit=1")
                        .retrieve()
                        .toEntity(UnifiedSearchResponse.class);
        assertThat(limited.getBody()).isNotNull();
        assertThat(limited.getBody().results()).hasSize(1);
        assertThat(limited.getBody().results().getFirst().kind()).isEqualTo(SearchKind.PLACE);

        JsonNode rawSchema =
                JsonMapper.builder()
                        .build()
                        .readTree(
                                client.get()
                                        .uri(TestEnvironment.API_DOCS_PATH)
                                        .retrieve()
                                        .body(String.class));
        assertThat(rawSchema.path("paths").has("/api/v1/atlas/search")).isTrue();
    }

    private void seedBoundaries(RestClient client) {
        ResponseEntity<BoundarySeedResultView> seeded =
                client.post()
                        .uri("/api/v1/atlas/boundaries/seed")
                        .retrieve()
                        .toEntity(BoundarySeedResultView.class);
        assertThat(seeded.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(seeded.getBody()).isNotNull();
        assertThat(seeded.getBody().countriesUpserted()).isEqualTo(3);
        assertThat(seeded.getBody().admin1Upserted()).isEqualTo(2);
    }

    private void insertPlace(UUID userId, String name, String cityName, double lng, double lat) {
        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, city_name, geom, coord_source,
                     category, category_source, derived_role)
                VALUES
                    (:id, :userId, :name, :cityName, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326), 'TAKEOUT',
                     'LANDMARK', 'HEURISTIC', 'BACKLOG')
                """,
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("userId", userId)
                        .addValue("name", name)
                        .addValue("cityName", cityName)
                        .addValue("lng", lng)
                        .addValue("lat", lat));
    }
}
