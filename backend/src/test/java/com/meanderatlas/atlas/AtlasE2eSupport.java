package com.meanderatlas.atlas;

import com.meanderatlas.TestEnvironment;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.client.RestClient;

final class AtlasE2eSupport {

    static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final List<String> TEST_REGION_CODES =
            List.of(
                    "PL-API",
                    "JP-API",
                    "PL-12-API",
                    "JP-26-API",
                    "NL-OVERSEAS",
                    "AQ-TEST",
                    "BR-TEST");

    private AtlasE2eSupport() {}

    static RestClient client(int port) {
        return RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
    }

    static void cleanupTestRows(NamedParameterJdbcTemplate jdbc) {
        jdbc.update("DELETE FROM places WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update(
                "DELETE FROM region_boundaries WHERE code IN (:codes)",
                Map.of("codes", TEST_REGION_CODES));
    }

    static SeededDataset seedAtlasDataset(NamedParameterJdbcTemplate jdbc) {
        jdbc.update("DELETE FROM places WHERE user_id = :userId", Map.of("userId", USER_ID));

        UUID plCountryId = UUID.randomUUID();
        UUID jpCountryId = UUID.randomUUID();
        UUID plAdmin1Id = UUID.randomUUID();
        UUID jpAdmin1Id = UUID.randomUUID();

        insertBoundary(
                jdbc,
                plCountryId,
                "COUNTRY",
                "PL-API",
                "PL-API",
                "Poland",
                "MULTIPOLYGON(((19.0 49.0, 21.0 49.0, 21.0 51.0, 19.0 51.0, 19.0 49.0)))");
        insertBoundary(
                jdbc,
                jpCountryId,
                "COUNTRY",
                "JP-API",
                "JP-API",
                "Japan",
                "MULTIPOLYGON(((135.0 34.0, 136.0 34.0, 136.0 35.5, 135.0 35.5, 135.0 34.0)))");
        insertBoundary(
                jdbc,
                plAdmin1Id,
                "ADMIN1",
                "PL-12-API",
                "PL-API",
                "Malopolskie",
                "MULTIPOLYGON(((19.5 49.8, 20.5 49.8, 20.5 50.3, 19.5 50.3, 19.5 49.8)))");
        insertBoundary(
                jdbc,
                jpAdmin1Id,
                "ADMIN1",
                "JP-26-API",
                "JP-API",
                "Kyoto",
                "MULTIPOLYGON(((135.5 34.8, 135.9 34.8, 135.9 35.2, 135.5 35.2, 135.5 34.8)))");

        UUID wawelId = UUID.randomUUID();
        UUID halaId = UUID.randomUUID();
        UUID fushimiId = UUID.randomUUID();
        UUID hotelId = UUID.randomUUID();

        insertPlace(
                jdbc,
                wawelId,
                "Wawel Royal Castle",
                19.9354,
                50.0540,
                "LANDMARK",
                "castle",
                "MUST_SEE",
                "PL-API",
                plAdmin1Id,
                "Krakow");
        insertPlace(
                jdbc,
                halaId,
                "Hala Targowa",
                19.9470,
                50.0580,
                "RESTAURANT",
                "market",
                "FAVORITE",
                "PL-API",
                plAdmin1Id,
                "Krakow");
        insertPlace(
                jdbc,
                fushimiId,
                "Fushimi Inari Taisha",
                135.7727,
                34.9671,
                "SACRAL",
                "shrine",
                "BACKLOG",
                "JP-API",
                jpAdmin1Id,
                "Kyoto");
        insertPlace(
                jdbc,
                hotelId,
                "Kyoto Garden Hotel",
                135.7600,
                35.0100,
                "HOTEL",
                "hotel",
                "PREFERRED_HOTEL",
                "JP-API",
                jpAdmin1Id,
                "Kyoto");
        jdbc.update(
                "UPDATE places SET photo_url = :photoUrl WHERE id = :id",
                Map.of(
                        "id",
                        hotelId,
                        "photoUrl",
                        "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a9/Kyoto.jpg/640px-Kyoto.jpg"));

        Instant wawelVisitAt = Instant.parse("2026-08-10T09:00:00Z");
        Instant triageAt = Instant.parse("2026-08-15T11:00:00Z");
        insertVisitState(jdbc, wawelId, "VISITED", "TIMELINE", 2, wawelVisitAt, wawelVisitAt);
        insertVisitState(jdbc, fushimiId, "NEEDS_TRIAGE", "TIMELINE", 0, null, triageAt);

        insertMembership(jdbc, wawelId, "Starred", "STARRED", "Golden landmark");
        insertMembership(jdbc, halaId, "Ulubione", "FAVORITE", "Great pierogi");
        insertMembership(jdbc, fushimiId, "Want to go", "WANT_TO_GO", "Red torii");
        insertMembership(jdbc, hotelId, "Starred", "STARRED", "Basecamp stay");

        return new SeededDataset(wawelId, halaId, fushimiId, hotelId, plAdmin1Id);
    }

    static AtlasPlaceView findById(List<AtlasPlaceView> places, UUID id) {
        return places.stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }

    static void insertBoundary(
            NamedParameterJdbcTemplate jdbc,
            UUID id,
            String level,
            String code,
            String countryCode,
            String name,
            String wkt) {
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

    static void insertPlaceWithoutRegion(
            NamedParameterJdbcTemplate jdbc, UUID id, String name, double lng, double lat) {
        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, geom, coord_source,
                     category, category_source, derived_role)
                VALUES
                    (:id, :userId, :name, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326), 'TAKEOUT',
                     'LANDMARK', 'HEURISTIC', 'BACKLOG')
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("userId", USER_ID)
                        .addValue("name", name)
                        .addValue("lng", lng)
                        .addValue("lat", lat));
    }

    private static void insertPlace(
            NamedParameterJdbcTemplate jdbc,
            UUID id,
            String name,
            double lng,
            double lat,
            String category,
            String subcategory,
            String derivedRole,
            String countryCode,
            UUID admin1Id,
            String cityName) {
        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, geom, coord_source, category, subcategory,
                     category_source, derived_role, country_code, admin1_id, city_name)
                VALUES
                    (:id, :userId, :name, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326), 'TAKEOUT',
                     :category, :subcategory, 'HEURISTIC', :derivedRole, :countryCode, :admin1Id, :cityName)
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("userId", USER_ID)
                        .addValue("name", name)
                        .addValue("lng", lng)
                        .addValue("lat", lat)
                        .addValue("category", category)
                        .addValue("subcategory", subcategory)
                        .addValue("derivedRole", derivedRole)
                        .addValue("countryCode", countryCode)
                        .addValue("admin1Id", admin1Id)
                        .addValue("cityName", cityName));
    }

    private static void insertVisitState(
            NamedParameterJdbcTemplate jdbc,
            UUID placeId,
            String status,
            String source,
            int visitCount,
            @Nullable Instant firstVisitedAt,
            @Nullable Instant lastVisitedAt) {
        jdbc.update(
                """
                INSERT INTO place_visit_state
                    (place_id, user_id, status, source, visit_count, first_visited_at, last_visited_at)
                VALUES
                    (:placeId, :userId, :status, :source, :visitCount, :firstVisitedAt, :lastVisitedAt)
                """,
                new MapSqlParameterSource()
                        .addValue("placeId", placeId)
                        .addValue("userId", USER_ID)
                        .addValue("status", status)
                        .addValue("source", source)
                        .addValue("visitCount", visitCount)
                        .addValue(
                                "firstVisitedAt",
                                firstVisitedAt == null
                                        ? null
                                        : OffsetDateTime.ofInstant(firstVisitedAt, ZoneOffset.UTC),
                                Types.TIMESTAMP_WITH_TIMEZONE)
                        .addValue(
                                "lastVisitedAt",
                                lastVisitedAt == null
                                        ? null
                                        : OffsetDateTime.ofInstant(lastVisitedAt, ZoneOffset.UTC),
                                Types.TIMESTAMP_WITH_TIMEZONE));
    }

    private static void insertMembership(
            NamedParameterJdbcTemplate jdbc,
            UUID placeId,
            String listName,
            String listKind,
            String note) {
        jdbc.update(
                """
                INSERT INTO place_memberships
                    (id, place_id, user_id, list_name, list_kind, note)
                VALUES
                    (:id, :placeId, :userId, :listName, :listKind, :note)
                """,
                Map.of(
                        "id", UUID.randomUUID(),
                        "placeId", placeId,
                        "userId", USER_ID,
                        "listName", listName,
                        "listKind", listKind,
                        "note", note));
    }

    record SeededDataset(
            UUID wawelId, UUID halaId, UUID fushimiId, UUID hotelId, UUID plAdmin1Id) {}
}
