package com.meanderatlas.ingestion;

import static com.meanderatlas.ingestion.OpenCatalogTestData.BARBAKAN_THUMB_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.EMPTY_GEOSEARCH;
import static com.meanderatlas.ingestion.OpenCatalogTestData.NO_FEATURES;
import static com.meanderatlas.ingestion.OpenCatalogTestData.WAWEL_THUMB_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.commonsThumbResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyFeature;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyPoiWithHours;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geosearchHit;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geosearchResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.overpassResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.overpassWay;
import static com.meanderatlas.ingestion.OpenCatalogTestData.pageImagesResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.photonPoi;
import static com.meanderatlas.ingestion.OpenCatalogTestData.photonResponse;

import com.meanderatlas.atlas.AtlasPlaceView;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;

final class EnrichmentE2eSupport {

    static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    static final AtomicInteger OVERPASS_MIRROR_1_CALLS = new AtomicInteger();
    static final AtomicInteger OVERPASS_MIRROR_2_CALLS = new AtomicInteger();
    static final AtomicInteger GEOAPIFY_CALLS = new AtomicInteger();

    static volatile boolean overpassTimedOut;
    static volatile boolean overpassMirror1BadGateway;
    static volatile boolean overpassMirror2BadGateway;
    static volatile boolean geoapifyHasThePlace;

    private static @Nullable HttpServer mockApiServer;
    private static int mockPort;

    private EnrichmentE2eSupport() {}

    static void startMockHttpServer() throws IOException {
        HttpServer server =
                HttpServer.create(
                        new InetSocketAddress(
                                InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), 0),
                        0);
        server.createContext("/overpass-mirror-1", EnrichmentE2eSupport::handleOverpassMirror1);
        server.createContext("/overpass-mirror-2", EnrichmentE2eSupport::handleOverpassMirror2);
        server.createContext("/photon", EnrichmentE2eSupport::handlePhoton);
        server.createContext("/geoapify", EnrichmentE2eSupport::handleGeoapify);
        server.createContext("/commons", EnrichmentE2eSupport::handleCommons);
        server.createContext("/wiki", EnrichmentE2eSupport::handleWikipedia);
        server.createContext("/wikidata", EnrichmentE2eSupport::handleWikidata);
        server.start();
        mockApiServer = server;
        mockPort = server.getAddress().getPort();
    }

    static void stopMockHttpServer() {
        if (mockApiServer != null) {
            mockApiServer.stop(0);
        }
    }

    static void registerEnrichmentProperties(DynamicPropertyRegistry registry, Path tempRoot) {
        String baseUrl = "http://127.0.0.1:" + mockPort;
        registry.add("app.boundaries-dir", () -> tempRoot.resolve("boundaries").toString());
        registry.add("app.boundaries-auto-seed", () -> "false");
        registry.add("app.imports-dir", () -> tempRoot.resolve("imports").toString());
        registry.add("app.enrichment.enabled", () -> "true");
        registry.add("app.enrichment.batch-size", () -> "10");
        registry.add("app.enrichment.max-retries", () -> "2");
        registry.add("app.enrichment.overpass-min-interval-ms", () -> "0");
        registry.add("app.enrichment.photon-min-interval-ms", () -> "0");
        registry.add("app.enrichment.drain-poll-interval-ms", () -> "600000");
        registry.add("app.enrichment.requeue-poll-interval-ms", () -> "600000");
        registry.add("app.enrichment.overpass-url", () -> "");
        registry.add(
                "app.enrichment.overpass-mirrors",
                () -> baseUrl + "/overpass-mirror-1," + baseUrl + "/overpass-mirror-2");
        registry.add("app.enrichment.photon-url", () -> baseUrl + "/photon");
        registry.add("app.enrichment.geoapify-url", () -> baseUrl + "/geoapify");
        registry.add("app.enrichment.geoapify-api-key", () -> "test-key");
        registry.add("app.enrichment.geoapify-min-interval-ms", () -> "0");
        registry.add("app.enrichment.wikimedia-commons-api-url", () -> baseUrl + "/commons");
        registry.add("app.enrichment.wikipedia-rest-url-template", () -> baseUrl + "/wiki/{lang}");
        registry.add("app.enrichment.wikidata-api-url", () -> baseUrl + "/wikidata");
    }

    static void cleanupDatabase(NamedParameterJdbcTemplate jdbc) {
        jdbc.update(
                "DELETE FROM resolution_jobs WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update(
                "DELETE FROM import_batches WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update("DELETE FROM places WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update("DELETE FROM region_boundaries", Map.of());
        overpassTimedOut = false;
        overpassMirror1BadGateway = false;
        overpassMirror2BadGateway = false;
        geoapifyHasThePlace = false;
        OVERPASS_MIRROR_1_CALLS.set(0);
        OVERPASS_MIRROR_2_CALLS.set(0);
        GEOAPIFY_CALLS.set(0);
    }

    static @Nullable String jobOutcomeOf(NamedParameterJdbcTemplate jdbc, UUID placeId) {
        return jdbc.queryForObject(
                "SELECT outcome FROM resolution_jobs WHERE place_id = :placeId",
                Map.of("placeId", placeId),
                String.class);
    }

    static @Nullable String jobStatusOf(NamedParameterJdbcTemplate jdbc, UUID placeId) {
        return jdbc.queryForObject(
                "SELECT status FROM resolution_jobs WHERE place_id = :placeId",
                Map.of("placeId", placeId),
                String.class);
    }

    static void insertSkippedEnrichJob(
            NamedParameterJdbcTemplate jdbc, UUID placeId, String outcome, String reason) {
        jdbc.update(
                """
                INSERT INTO resolution_jobs (
                    id, user_id, place_id, job_type, status, attempts, outcome, last_error
                )
                VALUES (
                    :id, :userId, :placeId, 'OPEN_CATALOG_ENRICH', 'SKIPPED', 3, :outcome, :reason
                )
                """,
                Map.of(
                        "id",
                        UUID.randomUUID(),
                        "userId",
                        USER_ID,
                        "placeId",
                        placeId,
                        "outcome",
                        outcome,
                        "reason",
                        reason));
    }

    static Map<String, @Nullable Object> placeColumns(
            NamedParameterJdbcTemplate jdbc, UUID placeId) {
        return jdbc.queryForMap(
                "SELECT coord_source, category, photo_url FROM places WHERE id = :id",
                Map.of("id", placeId));
    }

    static int placeCount(NamedParameterJdbcTemplate jdbc) {
        return Objects.requireNonNull(
                jdbc.queryForObject(
                        "SELECT count(*) FROM places WHERE user_id = :userId",
                        Map.of("userId", USER_ID),
                        Integer.class));
    }

    static List<@Nullable String> jobStates(NamedParameterJdbcTemplate jdbc) {
        return jdbc.queryForList(
                "SELECT status || ':' || attempts FROM resolution_jobs WHERE user_id = :userId",
                Map.of("userId", USER_ID),
                String.class);
    }

    static void insertInProgressEnrichJob(
            NamedParameterJdbcTemplate jdbc, UUID placeId, String claimedAgo) {
        jdbc.update(
                """
                INSERT INTO resolution_jobs (
                    id, user_id, place_id, job_type, status, attempts, updated_at
                )
                VALUES (
                    :id, :userId, :placeId, 'OPEN_CATALOG_ENRICH', 'IN_PROGRESS', 1,
                    now() - CAST(:claimedAgo AS interval)
                )
                """,
                Map.of(
                        "id",
                        UUID.randomUUID(),
                        "userId",
                        USER_ID,
                        "placeId",
                        placeId,
                        "claimedAgo",
                        claimedAgo));
    }

    static UUID insertPlace(
            NamedParameterJdbcTemplate jdbc,
            String name,
            double lat,
            double lng,
            String coordSource,
            String category,
            String categorySource) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO places (
                    id, user_id, canonical_name, geom, coord_source,
                    category, category_source, derived_role
                )
                VALUES (
                    :id, :userId, :name, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326), :coordSource,
                    :category, :categorySource, 'BACKLOG'
                )
                """,
                Map.of(
                        "id",
                        id,
                        "userId",
                        USER_ID,
                        "name",
                        name,
                        "lng",
                        lng,
                        "lat",
                        lat,
                        "coordSource",
                        coordSource,
                        "category",
                        category,
                        "categorySource",
                        categorySource));
        return id;
    }

    static void insertEnrichJob(NamedParameterJdbcTemplate jdbc, UUID placeId) {
        jdbc.update(
                """
                INSERT INTO resolution_jobs (id, user_id, place_id, job_type, status, attempts)
                VALUES (:id, :userId, :placeId, 'OPEN_CATALOG_ENRICH', 'PENDING', 0)
                """,
                Map.of("id", UUID.randomUUID(), "userId", USER_ID, "placeId", placeId));
    }

    static UUID insertImportBatch(NamedParameterJdbcTemplate jdbc) {
        UUID batchId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO import_batches (
                    id, user_id, google_account, content_sha256, source_type, status, record_count
                )
                VALUES (:id, :userId, 'personal', :sha, 'LOCAL_DIRECTORY', 'COMPLETED', 2)
                """,
                Map.of("id", batchId, "userId", USER_ID, "sha", UUID.randomUUID().toString()));
        return batchId;
    }

    static void insertCoordinateLookupJob(
            NamedParameterJdbcTemplate jdbc,
            UUID batchId,
            String title,
            String url,
            String payloadJson) {
        UUID recordId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO import_records (
                    id, batch_id, user_id, google_account, record_type, source_file,
                    raw_title, raw_url, payload_json
                )
                VALUES (
                    :id, :batchId, :userId, 'personal', 'SAVED_CSV', 'Want to go.csv',
                    :title, :url, CAST(:payloadJson AS jsonb)
                )
                """,
                new MapSqlParameterSource()
                        .addValue("id", recordId)
                        .addValue("batchId", batchId)
                        .addValue("userId", USER_ID)
                        .addValue("title", title, Types.VARCHAR)
                        .addValue("url", url, Types.VARCHAR)
                        .addValue("payloadJson", payloadJson));
        jdbc.update(
                """
                INSERT INTO resolution_jobs (
                    id, user_id, import_record_id, job_type, status, attempts
                )
                VALUES (:id, :userId, :recordId, 'COORDINATE_LOOKUP', 'PENDING', 0)
                """,
                Map.of("id", UUID.randomUUID(), "userId", USER_ID, "recordId", recordId));
    }

    static AtlasPlaceView findByName(List<AtlasPlaceView> places, String name) {
        return places.stream()
                .filter(p -> name.equals(p.canonicalName()))
                .findFirst()
                .orElseThrow();
    }

    private static void handleOverpassMirror1(HttpExchange exchange) throws IOException {
        OVERPASS_MIRROR_1_CALLS.incrementAndGet();
        if (overpassMirror1BadGateway) {
            respondStatus(exchange, 502, "{\"error\":\"bad gateway\"}");
            return;
        }
        handleOverpass(exchange);
    }

    private static void handleOverpassMirror2(HttpExchange exchange) throws IOException {
        OVERPASS_MIRROR_2_CALLS.incrementAndGet();
        if (overpassMirror2BadGateway) {
            respondStatus(exchange, 502, "{\"error\":\"bad gateway\"}");
            return;
        }
        handleOverpass(exchange);
    }

    private static void handleOverpass(HttpExchange exchange) throws IOException {
        if (overpassTimedOut) {
            respondJson(
                    exchange,
                    "{\"remark\":\"runtime error: Query timed out in \\\"query\\\" at line 3: Query timed out\"}");
            return;
        }
        respondJson(
                exchange,
                overpassResponse(
                        overpassWay(
                                1001,
                                50.0541,
                                19.9355,
                                Map.of(
                                        "name", "Zamek Królewski na Wawelu",
                                        "name:en", "Wawel Royal Castle",
                                        "historic", "castle",
                                        "addr:city", "Kraków",
                                        "opening_hours", "Mo-Su 09:00-17:00",
                                        "wikimedia_commons", "File:Wawel.jpg")),
                        overpassWay(
                                1002,
                                50.0654,
                                19.9416,
                                Map.of(
                                        "name", "Barbakan",
                                        "name:en", "Kraków Barbican",
                                        "historic", "fort",
                                        "addr:city", "Kraków"))));
    }

    private static void handlePhoton(HttpExchange exchange) throws IOException {
        String query = Objects.requireNonNullElse(exchange.getRequestURI().getRawQuery(), "");
        String body =
                query.contains("Camelot")
                        ? photonResponse(
                                photonPoi(
                                        "N/2002",
                                        "amenity=cafe",
                                        "Cafe Camelot",
                                        "Kraków",
                                        "pl",
                                        50.0631,
                                        19.9392))
                        : query.contains("Sukiennice")
                                ? photonResponse(
                                        photonPoi(
                                                "W/3003",
                                                "tourism=museum",
                                                "Sukiennice",
                                                "Kraków",
                                                "pl",
                                                50.0617,
                                                19.9373))
                                : NO_FEATURES;
        respondJson(exchange, body);
    }

    private static void handleGeoapify(HttpExchange exchange) throws IOException {
        GEOAPIFY_CALLS.incrementAndGet();
        if (!geoapifyHasThePlace) {
            respondStatus(exchange, 502, "{\"error\":\"geoapify unavailable\"}");
            return;
        }
        respondJson(
                exchange,
                geoapifyResponse(
                        List.of(
                                geoapifyFeature(
                                        geoapifyPoiWithHours(
                                                "Wawel Royal Castle",
                                                "Kraków",
                                                "PL",
                                                50.0541,
                                                19.9355,
                                                List.of("tourism.sights.castle"),
                                                "Mo-Su 09:00-17:00")))));
    }

    private static void handleCommons(HttpExchange exchange) throws IOException {
        respondJson(exchange, commonsThumbResponse(WAWEL_THUMB_URL));
    }

    private static void handleWikipedia(HttpExchange exchange) throws IOException {
        String query = Objects.requireNonNullElse(exchange.getRequestURI().getRawQuery(), "");
        if (query.contains("list=geosearch") && query.contains("50.065400")) {
            respondJson(exchange, geosearchResponse(geosearchHit(202, "Kraków Barbican", 10.0)));
            return;
        }
        if (query.contains("prop=pageimages") && query.contains("pageids=202")) {
            respondJson(exchange, pageImagesResponse(202, BARBAKAN_THUMB_URL));
            return;
        }
        respondJson(exchange, EMPTY_GEOSEARCH);
    }

    private static void handleWikidata(HttpExchange exchange) throws IOException {
        respondJson(exchange, "{}");
    }

    private static void respondJson(HttpExchange exchange, String json) throws IOException {
        respondStatus(exchange, 200, json);
    }

    private static void respondStatus(HttpExchange exchange, int status, String json)
            throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
