package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.TestEnvironment;
import com.meanderatlas.atlas.adapter.web.dto.AtlasStatsView;
import com.meanderatlas.atlas.adapter.web.dto.BulkAssignListRequest;
import com.meanderatlas.atlas.adapter.web.dto.CountryStatView;
import com.meanderatlas.atlas.adapter.web.dto.EarthLandCoverageView;
import com.meanderatlas.atlas.adapter.web.dto.ListAssignMode;
import com.meanderatlas.atlas.adapter.web.dto.ListFacetView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceListEntryRequest;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceListsRequest;
import com.meanderatlas.shared.ListKind;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AtlasStatsE2eTest implements PostgisContainer {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final List<String> TEST_REGION_CODES =
            List.of("EQ", "ZZ", "AQ", "TT", "NG", "EQ-1", "ZZ-1");
    private static final double EQUATORIAL_COUNTRY_AREA_KM2 = 1_227_877.192;
    private static final double EQUATORIAL_ADMIN1_AREA_KM2 = 307_541.814;
    private static final double AREA_TOLERANCE_KM2 = 1.0;

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @AfterEach
    void cleanupTestRows() {
        jdbc.update(
                "DELETE FROM list_preferences WHERE user_id = :userId AND list_name IN (:names)",
                Map.of(
                        "userId",
                        USER_ID,
                        "names",
                        List.of(
                                "Emptied List A",
                                "Emptied List B",
                                "Emptied List C",
                                "Emptied List D",
                                "Single Move List",
                                "Single Move Target")));
        jdbc.update("DELETE FROM places WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update(
                "DELETE FROM region_boundaries WHERE code IN (:codes)",
                Map.of("codes", TEST_REGION_CODES));
    }

    @Test
    void derivesEarthLandCoverageFromVisitedCountryAndAdmin1Polygons() {
        seedStatsDataset();
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();

        AtlasStatsView stats =
                client.get().uri("/api/v1/atlas/stats").retrieve().body(AtlasStatsView.class);

        assertThat(stats).isNotNull();
        assertThat(stats.countries())
                .contains(
                        new CountryStatView("EQ", "Equatoria Test", 1, 1),
                        new CountryStatView("ZZ", "Zedland Test", 1, 0),
                        new CountryStatView("AQ", "Antarctica Test", 1, 1),
                        new CountryStatView("TT", "Triage Test", 1, 0),
                        new CountryStatView("NB", "NB", 1, 1));
        assertThat(stats.countries()).noneMatch(country -> country.countryCode().equals("NG"));

        EarthLandCoverageView coverage = stats.earthLandCoverage();
        assertThat(coverage.earthLandAreaKm2()).isEqualTo(148_940_000.0);
        assertThat(coverage.countryVisitedAreaKm2())
                .isCloseTo(EQUATORIAL_COUNTRY_AREA_KM2, within(AREA_TOLERANCE_KM2));
        assertThat(coverage.admin1VisitedAreaKm2())
                .isCloseTo(EQUATORIAL_ADMIN1_AREA_KM2, within(AREA_TOLERANCE_KM2));
        assertThat(coverage.countryVisitedRatio())
                .isCloseTo(EQUATORIAL_COUNTRY_AREA_KM2 / 148_940_000.0, within(0.0000000001));
        assertThat(coverage.admin1VisitedRatio())
                .isCloseTo(EQUATORIAL_ADMIN1_AREA_KM2 / 148_940_000.0, within(0.0000000001));
        assertThat(coverage.countryVisitedAreaKm2())
                .isLessThan(EQUATORIAL_COUNTRY_AREA_KM2 + EQUATORIAL_ADMIN1_AREA_KM2 - 1_000.0);
    }

    @Test
    void keepsEmptiedListsAsZeroCountFacetsSoPreferencesStayRestorable() {
        UUID placeId = UUID.fromString("33333333-3333-4333-8333-333333333333");
        insertPlace(placeId, "Emptied List Place", 19.9354, 50.0540, "PL", null);
        insertListMembership(placeId, "Emptied List A", "CUSTOM");

        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        client.post()
                .uri("/api/v1/atlas/lists/bulk-assign")
                .body(
                        new BulkAssignListRequest(
                                List.of(placeId),
                                "Emptied List B",
                                ListKind.CUSTOM,
                                ListAssignMode.MOVE,
                                "Emptied List A"))
                .retrieve()
                .toBodilessEntity();

        AtlasStatsView stats =
                client.get().uri("/api/v1/atlas/stats").retrieve().body(AtlasStatsView.class);

        assertThat(stats).isNotNull();
        assertThat(stats.lists())
                .contains(new ListFacetView("Emptied List A", ListKind.CUSTOM, 0, null, false))
                .contains(new ListFacetView("Emptied List B", ListKind.CUSTOM, 1, null, false));
    }

    @Test
    void keepsAColouredHiddenPreferenceWhenABulkMoveEmptiesItsList() {
        UUID placeId = UUID.fromString("44444444-4444-4444-8444-444444444444");
        insertPlace(placeId, "Coloured Emptied Place", 19.94, 50.06, "PL", null);
        insertListMembership(placeId, "Emptied List C", "CUSTOM");
        insertListPreference("Emptied List C", "#AA3344", true);

        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        client.post()
                .uri("/api/v1/atlas/lists/bulk-assign")
                .body(
                        new BulkAssignListRequest(
                                List.of(placeId),
                                "Emptied List D",
                                ListKind.CUSTOM,
                                ListAssignMode.MOVE,
                                "Emptied List C"))
                .retrieve()
                .toBodilessEntity();

        AtlasStatsView stats =
                client.get().uri("/api/v1/atlas/stats").retrieve().body(AtlasStatsView.class);

        assertThat(stats).isNotNull();
        assertThat(stats.lists())
                .contains(new ListFacetView("Emptied List C", ListKind.CUSTOM, 0, "#AA3344", true));
    }

    @Test
    void keepsASinglePlaceMoveFromLeavingAnUnrestorableEmptyList() {
        UUID placeId = UUID.fromString("55555555-5555-4555-8555-555555555555");
        insertPlace(placeId, "Single Move Place", 19.95, 50.07, "PL", null);
        insertListMembership(placeId, "Single Move List", "CUSTOM");

        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        client.put()
                .uri("/api/v1/atlas/places/{id}/lists", placeId)
                .body(
                        new UpdatePlaceListsRequest(
                                List.of(
                                        new PlaceListEntryRequest(
                                                "Single Move Target", ListKind.CUSTOM))))
                .retrieve()
                .toBodilessEntity();

        AtlasStatsView stats =
                client.get().uri("/api/v1/atlas/stats").retrieve().body(AtlasStatsView.class);

        assertThat(stats).isNotNull();
        assertThat(stats.lists())
                .contains(new ListFacetView("Single Move List", ListKind.CUSTOM, 0, null, false))
                .contains(new ListFacetView("Single Move Target", ListKind.CUSTOM, 1, null, false));
    }

    private void insertListPreference(String listName, String colorHex, boolean hidden) {
        jdbc.update(
                """
                INSERT INTO list_preferences (user_id, list_name, color_hex, hidden)
                VALUES (:userId, :listName, :colorHex, :hidden)
                """,
                new MapSqlParameterSource()
                        .addValue("userId", USER_ID)
                        .addValue("listName", listName)
                        .addValue("colorHex", colorHex)
                        .addValue("hidden", hidden));
    }

    private void insertListMembership(UUID placeId, String listName, String listKind) {
        jdbc.update(
                """
                INSERT INTO place_memberships (id, place_id, user_id, list_name, list_kind)
                VALUES (:id, :placeId, :userId, :listName, :listKind)
                """,
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("placeId", placeId)
                        .addValue("userId", USER_ID)
                        .addValue("listName", listName)
                        .addValue("listKind", listKind));
    }

    private void seedStatsDataset() {
        jdbc.update("DELETE FROM region_boundaries WHERE code = :code", Map.of("code", "AQ"));
        UUID equatoriaId = UUID.randomUUID();
        UUID zedlandId = UUID.randomUUID();
        UUID antarcticaId = UUID.randomUUID();
        UUID triageId = UUID.randomUUID();
        UUID nullGeomId = UUID.randomUUID();
        UUID equatoriaAdmin1Id = UUID.randomUUID();
        UUID zedlandAdmin1Id = UUID.randomUUID();

        insertBoundary(
                equatoriaId,
                "COUNTRY",
                "EQ",
                "EQ",
                "Equatoria Test",
                "MULTIPOLYGON(((0 0, 10 0, 10 10, 0 10, 0 0)))");
        insertBoundary(
                zedlandId,
                "COUNTRY",
                "ZZ",
                "ZZ",
                "Zedland Test",
                "MULTIPOLYGON(((20 0, 30 0, 30 10, 20 10, 20 0)))");
        insertBoundary(
                antarcticaId,
                "COUNTRY",
                "AQ",
                "AQ",
                "Antarctica Test",
                "MULTIPOLYGON(((-10 -80, 0 -80, 0 -70, -10 -70, -10 -80)))");
        insertBoundary(
                equatoriaAdmin1Id,
                "ADMIN1",
                "EQ-1",
                "EQ",
                "Equatoria Coast",
                "MULTIPOLYGON(((0 0, 5 0, 5 5, 0 5, 0 0)))");
        insertBoundary(
                zedlandAdmin1Id,
                "ADMIN1",
                "ZZ-1",
                "ZZ",
                "Zedland Coast",
                "MULTIPOLYGON(((20 0, 25 0, 25 5, 20 5, 20 0)))");
        insertBoundary(
                triageId,
                "COUNTRY",
                "TT",
                "TT",
                "Triage Test",
                "MULTIPOLYGON(((30 0, 40 0, 40 10, 30 10, 30 0)))");
        insertBoundary(
                nullGeomId,
                "COUNTRY",
                "NG",
                "NG",
                "Null Geom Test",
                "MULTIPOLYGON(((50 0, 60 0, 60 10, 50 10, 50 0)))");

        UUID visitedEquatoriaId = UUID.randomUUID();
        UUID unvisitedZedlandId = UUID.randomUUID();
        UUID visitedAntarcticaId = UUID.randomUUID();
        UUID needsTriageId = UUID.randomUUID();
        UUID noBoundaryId = UUID.randomUUID();
        UUID nullGeomPlaceId = UUID.randomUUID();
        insertPlace(visitedEquatoriaId, "Equator Monument", 0.5, 0.5, "EQ", equatoriaAdmin1Id);
        insertPlace(unvisitedZedlandId, "Zedland Lookout", 20.5, 0.5, "ZZ", zedlandAdmin1Id);
        insertPlace(visitedAntarcticaId, "Polar Station", -0.5, -75.0, "AQ", null);
        insertPlace(needsTriageId, "Triage Viewpoint", 30.5, 0.5, "TT", null);
        insertPlace(noBoundaryId, "Unmapped Outpost", 40.5, 0.5, "NB", null);
        insertPlaceWithoutGeom(nullGeomPlaceId, "Null Geom Outpost", "NG");

        insertVisitedState(visitedEquatoriaId);
        insertVisitedState(visitedAntarcticaId);
        insertVisitedState(noBoundaryId);
        insertVisitedState(nullGeomPlaceId);
        insertUnvisitedState(unvisitedZedlandId);
        insertNeedsTriageState(needsTriageId);
    }

    private void insertBoundary(
            UUID id, String level, String code, String countryCode, String name, String wkt) {
        jdbc.update(
                """
                INSERT INTO region_boundaries
                    (id, region_level, code, country_code, name, geom, simplified_geom)
                VALUES
                    (:id, :level, :code, :countryCode, :name,
                     ST_GeomFromText(:wkt, 4326), ST_GeomFromText(:wkt, 4326))
                """,
                Map.of(
                        "id", id,
                        "level", level,
                        "code", code,
                        "countryCode", countryCode,
                        "name", name,
                        "wkt", wkt));
    }

    private void insertPlace(
            UUID id,
            String name,
            double lng,
            double lat,
            String countryCode,
            @Nullable UUID admin1Id) {
        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, geom, coord_source, category,
                     category_source, derived_role, country_code, admin1_id)
                VALUES
                    (:id, :userId, :name, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326), 'TAKEOUT',
                     'LANDMARK', 'HEURISTIC', 'BACKLOG', :countryCode, :admin1Id)
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("userId", USER_ID)
                        .addValue("name", name)
                        .addValue("lng", lng)
                        .addValue("lat", lat)
                        .addValue("countryCode", countryCode)
                        .addValue("admin1Id", admin1Id));
    }

    private void insertPlaceWithoutGeom(UUID id, String name, String countryCode) {
        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, coord_source, category,
                     category_source, derived_role, country_code)
                VALUES
                    (:id, :userId, :name, 'TAKEOUT', 'LANDMARK', 'HEURISTIC', 'BACKLOG',
                     :countryCode)
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("userId", USER_ID)
                        .addValue("name", name)
                        .addValue("countryCode", countryCode));
    }

    private void insertUnvisitedState(UUID placeId) {
        jdbc.update(
                """
                INSERT INTO place_visit_state
                    (place_id, user_id, status, visit_count)
                VALUES
                    (:placeId, :userId, 'UNVISITED', 0)
                """,
                Map.of("placeId", placeId, "userId", USER_ID));
    }

    private void insertNeedsTriageState(UUID placeId) {
        jdbc.update(
                """
                INSERT INTO place_visit_state
                    (place_id, user_id, status, source, visit_count)
                VALUES
                    (:placeId, :userId, 'NEEDS_TRIAGE', 'TIMELINE', 0)
                """,
                Map.of("placeId", placeId, "userId", USER_ID));
    }

    private void insertVisitedState(UUID placeId) {
        jdbc.update(
                """
                INSERT INTO place_visit_state
                    (place_id, user_id, status, source, visit_count)
                VALUES
                    (:placeId, :userId, 'VISITED', 'TIMELINE', 1)
                """,
                Map.of("placeId", placeId, "userId", USER_ID));
    }
}
