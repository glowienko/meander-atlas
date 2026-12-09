package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.atlas.adapter.web.dto.AtlasStatsView;
import com.meanderatlas.atlas.adapter.web.dto.CountryStatView;
import com.meanderatlas.atlas.adapter.web.dto.RegionDossierView;
import com.meanderatlas.atlas.adapter.web.dto.RegionSummaryView;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RegionBoundaryApiE2eTest implements PostgisContainer {

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @BeforeEach
    @AfterEach
    void cleanupTestRows() {
        AtlasE2eSupport.cleanupTestRows(jdbc);
    }

    @Test
    void queriesRegionsDossiersAndStatsWithMultiSelectFilters() {
        AtlasE2eSupport.seedAtlasDataset(jdbc);
        RestClient client = AtlasE2eSupport.client(port);

        verifyRegionsAndDossiers(client);
        verifyRegionFilterCounts(client);
        verifyStats(client);

        assertThatThrownBy(() ->
                        client.get()
                                .uri("/api/v1/atlas/regions/COUNTRY/UNKNOWN")
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);
    }

    @Test
    void focusesCountryBoundingBoxOnMainlandExcludingDistantOverseasTerritories() {
        RestClient client = AtlasE2eSupport.client(port);
        UUID nlBoundaryId = UUID.randomUUID();
        AtlasE2eSupport.insertBoundary(
                jdbc,
                nlBoundaryId,
                "COUNTRY",
                "NL-OVERSEAS",
                "NL-OVERSEAS",
                "Synthetic Netherlands",
                "MULTIPOLYGON(((3.5 51.0, 7.0 51.0, 7.0 53.5, 3.5 53.5, 3.5 51.0)),"
                        + "((-68.4 12.0, -68.1 12.0, -68.1 12.3, -68.4 12.3, -68.4 12.0)))");

        RegionDossierView dossier =
                client.get()
                        .uri("/api/v1/atlas/regions/COUNTRY/NL-OVERSEAS")
                        .retrieve()
                        .body(RegionDossierView.class);
        assertThat(dossier).isNotNull();
        assertThat(dossier.region().minLng()).isGreaterThan(3.0);
        assertThat(dossier.region().maxLng()).isLessThan(7.5);
        assertThat(dossier.region().minLat()).isGreaterThan(50.5);
        assertThat(dossier.region().maxLat()).isLessThan(54.0);
    }

    @Test
    void clampsPolarAntarcticaBoundarySoSouthernHemisphereMvtTilesReturn200() {
        RestClient client = AtlasE2eSupport.client(port);
        jdbc.update(
                """
                INSERT INTO region_boundaries
                    (id, region_level, code, country_code, name, geom, simplified_geom)
                VALUES
                    (:id, 'COUNTRY', 'AQ-TEST', 'AQ-TEST', 'Antarctica Test',
                     ST_GeomFromText(:wkt, 4326),
                     ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_ClipByBox2D(
                         ST_GeomFromText(:wkt, 4326),
                         ST_MakeEnvelope(-180.0, -85.05, 180.0, 85.05, 4326)
                     )), 3)))
                """,
                Map.of(
                        "id",
                        UUID.randomUUID(),
                        "wkt",
                        "MULTIPOLYGON(((-70.0 -90.0, -40.0 -90.0, -40.0 -65.0, -70.0 -65.0, -70.0 -90.0)))"));
        AtlasE2eSupport.insertBoundary(
                jdbc,
                UUID.randomUUID(),
                "COUNTRY",
                "BR-TEST",
                "BR-TEST",
                "Brazil Test",
                "MULTIPOLYGON(((-60.0 -25.0, -40.0 -25.0, -40.0 -5.0, -60.0 -5.0, -60.0 -25.0)))");

        ResponseEntity<byte[]> tileResponse =
                client.get()
                        .uri("/api/v1/atlas/tiles/regions/COUNTRY/1/0/1.mvt")
                        .retrieve()
                        .toEntity(byte[].class);
        assertThat(tileResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tileResponse.getBody()).isNotNull().isNotEmpty();
    }

    private static void verifyRegionFilterCounts(RestClient client) {
        List<RegionSummaryView> categoryRegionCounts =
                client.get()
                        .uri(
                                "/api/v1/atlas/regions?level=COUNTRY&category=LANDMARK&category=SACRAL")
                        .retrieve()
                        .body(new ParameterizedTypeReference<>() {});
        assertThat(categoryRegionCounts).isNotNull().hasSize(2);
        assertThat(categoryRegionCounts)
                .extracting(RegionSummaryView::code, RegionSummaryView::totalPlaces)
                .containsExactlyInAnyOrder(tuple("PL-API", 1), tuple("JP-API", 1));

        List<RegionSummaryView> listRegionCounts =
                client.get()
                        .uri("/api/v1/atlas/regions?level=COUNTRY&list=Starred&list=Ulubione")
                        .retrieve()
                        .body(new ParameterizedTypeReference<>() {});
        assertThat(listRegionCounts).isNotNull().hasSize(2);
        assertThat(listRegionCounts)
                .extracting(RegionSummaryView::code, RegionSummaryView::totalPlaces)
                .containsExactlyInAnyOrder(tuple("PL-API", 2), tuple("JP-API", 1));
    }

    private static void verifyRegionsAndDossiers(RestClient client) {
        List<RegionSummaryView> countries =
                client.get()
                        .uri("/api/v1/atlas/regions?level=COUNTRY")
                        .retrieve()
                        .body(new ParameterizedTypeReference<>() {});
        assertThat(countries).isNotNull().hasSize(2);

        List<RegionSummaryView> filteredCountries =
                client.get()
                        .uri(
                                "/api/v1/atlas/regions?level=COUNTRY&category=RESTAURANT&derivedRole=FAVORITE")
                        .retrieve()
                        .body(new ParameterizedTypeReference<>() {});
        assertThat(filteredCountries).isNotNull().hasSize(1);
        assertThat(filteredCountries.getFirst().code()).isEqualTo("PL-API");
        assertThat(filteredCountries.getFirst().totalPlaces()).isEqualTo(1);

        List<RegionSummaryView> plAdmin1Regions =
                client.get()
                        .uri("/api/v1/atlas/regions?level=ADMIN1&countryCode= pl-api ")
                        .retrieve()
                        .body(new ParameterizedTypeReference<>() {});
        assertThat(plAdmin1Regions).isNotNull().hasSize(1);
        assertThat(plAdmin1Regions.getFirst().code()).isEqualTo("PL-12-API");

        List<RegionSummaryView> sacralAdmin1Regions =
                client.get()
                        .uri("/api/v1/atlas/regions?level=ADMIN1&category=SACRAL")
                        .retrieve()
                        .body(new ParameterizedTypeReference<>() {});
        assertThat(sacralAdmin1Regions).isNotNull().hasSize(1);
        assertThat(sacralAdmin1Regions.getFirst().code()).isEqualTo("JP-26-API");

        RegionDossierView polandDossier =
                client.get()
                        .uri("/api/v1/atlas/regions/COUNTRY/PL-API")
                        .retrieve()
                        .body(RegionDossierView.class);
        assertThat(polandDossier).isNotNull();
        assertThat(polandDossier.region().totalPlaces()).isEqualTo(2);
        assertThat(polandDossier.region().visitedPlaces()).isEqualTo(1);
        assertThat(polandDossier.region().completionRatio()).isEqualTo(0.5);
        assertThat(polandDossier.childRegions()).hasSize(1);
        assertThat(polandDossier.places()).hasSize(2);

        RegionDossierView malopolskieDossier =
                client.get()
                        .uri("/api/v1/atlas/regions/ADMIN1/PL-12-API")
                        .retrieve()
                        .body(RegionDossierView.class);
        assertThat(malopolskieDossier).isNotNull();
        assertThat(malopolskieDossier.region().name()).isEqualTo("Malopolskie");
        assertThat(malopolskieDossier.places()).hasSize(2);
    }

    private static void verifyStats(RestClient client) {
        AtlasStatsView stats =
                client.get().uri("/api/v1/atlas/stats").retrieve().body(AtlasStatsView.class);
        assertThat(stats).isNotNull();
        assertThat(stats.totalMappedPlaces()).isEqualTo(4);
        assertThat(stats.visitedPlaces()).isEqualTo(1);
        assertThat(stats.unvisitedPlaces()).isEqualTo(2);
        assertThat(stats.needsTriagePlaces()).isEqualTo(1);
        assertThat(stats.visitedCountries()).isEqualTo(1);
        assertThat(stats.totalSavedCountries()).isEqualTo(2);
        assertThat(stats.visitedAdmin1Regions()).isEqualTo(1);
        assertThat(stats.totalSavedAdmin1Regions()).isEqualTo(2);
        assertThat(stats.countries())
                .contains(
                        new CountryStatView("PL-API", "Poland", 2, 1),
                        new CountryStatView("JP-API", "Japan", 2, 0));
        assertThat(stats.earthLandCoverage().earthLandAreaKm2()).isEqualTo(148_940_000.0);
        assertThat(stats.earthLandCoverage().countryVisitedAreaKm2()).isGreaterThan(0.0);
        assertThat(stats.earthLandCoverage().admin1VisitedAreaKm2()).isGreaterThan(0.0);
        double earthLandAreaKm2 = stats.earthLandCoverage().earthLandAreaKm2();
        assertThat(stats.earthLandCoverage().countryVisitedRatio())
                .isCloseTo(
                        stats.earthLandCoverage().countryVisitedAreaKm2() / earthLandAreaKm2,
                        within(1e-12));
        assertThat(stats.earthLandCoverage().admin1VisitedRatio())
                .isCloseTo(
                        stats.earthLandCoverage().admin1VisitedAreaKm2() / earthLandAreaKm2,
                        within(1e-12));
        assertThat(stats.lists()).hasSize(3);
    }
}
