package com.meanderatlas.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.TestEnvironment;
import com.meanderatlas.shared.CoordSource;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GeoapifyDisabledE2eTest implements PostgisContainer {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @TempDir static Path tempRoot;

    private static HttpServer stubServer;
    private static int stubPort;
    private static final AtomicInteger GEOAPIFY_CALLS = new AtomicInteger();

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @BeforeAll
    static void startStubServer() throws IOException {
        stubServer =
                HttpServer.create(
                        new InetSocketAddress(
                                InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), 0),
                        0);
        stubPort = stubServer.getAddress().getPort();
        stubServer.createContext("/overpass", exchange -> respond(exchange, 502, "{}"));
        stubServer.createContext("/geoapify", GeoapifyDisabledE2eTest::handleGeoapify);
        stubServer.start();
    }

    @AfterAll
    static void stopStubServer() {
        if (stubServer != null) {
            stubServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        String baseUrl = "http://127.0.0.1:" + stubPort;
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
        registry.add("app.enrichment.overpass-url", () -> baseUrl + "/overpass");
        registry.add("app.enrichment.photon-url", () -> baseUrl + "/photon");
        registry.add("app.enrichment.geoapify-url", () -> baseUrl + "/geoapify");
        registry.add("app.enrichment.geoapify-api-key", () -> "");
        registry.add("app.enrichment.geoapify-min-interval-ms", () -> "0");
    }

    @BeforeEach
    @AfterEach
    void cleanupDatabase() {
        jdbc.update(
                "DELETE FROM resolution_jobs WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update(
                "DELETE FROM import_batches WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update("DELETE FROM places WHERE user_id = :userId", Map.of("userId", USER_ID));
        GEOAPIFY_CALLS.set(0);
    }

    @Test
    void neverCallsGeoapifyWhenTheApiKeyIsBlank() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        UUID placeId = insertPlace("Wawel Royal Castle", 50.0540, 19.9354);
        insertEnrichJob(placeId);

        EnrichmentBatchResultView result =
                client.post()
                        .uri("/api/v1/imports/enrich?limit=10&dryRun=false")
                        .retrieve()
                        .body(EnrichmentBatchResultView.class);

        assertThat(result).isNotNull();
        assertThat(result.failedCount()).isZero();
        assertThat(result.deferredCount()).isEqualTo(1);
        assertThat(result.matchedCount()).isZero();
        assertThat(GEOAPIFY_CALLS.get()).isZero();
        assertThat(jobStatusOf(placeId)).isEqualTo("PENDING");
        assertThat(jobOutcomeOf(placeId)).isNull();
        assertThat(jobAttemptsOf(placeId)).isZero();
        assertThat(coordSourceOf(placeId)).isEqualTo(CoordSource.TAKEOUT_S2_APPROX);
    }

    private static void handleGeoapify(HttpExchange exchange) throws IOException {
        GEOAPIFY_CALLS.incrementAndGet();
        respond(exchange, 200, "{\"features\":[]}");
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private int jobAttemptsOf(UUID placeId) {
        Integer attempts =
                jdbc.queryForObject(
                        "SELECT attempts FROM resolution_jobs WHERE place_id = :placeId",
                        Map.of("placeId", placeId),
                        Integer.class);
        return attempts == null ? -1 : attempts;
    }

    private UUID insertPlace(String name, double lat, double lng) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO places (
                    id, user_id, canonical_name, geom, coord_source,
                    category, category_source, derived_role
                )
                VALUES (
                    :id, :userId, :name, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326),
                    'TAKEOUT_S2_APPROX', 'UNCATEGORIZED', 'HEURISTIC', 'BACKLOG'
                )
                """,
                Map.of(
                        "id", id,
                        "userId", USER_ID,
                        "name", name,
                        "lng", lng,
                        "lat", lat));
        return id;
    }

    private void insertEnrichJob(UUID placeId) {
        jdbc.update(
                """
                INSERT INTO resolution_jobs (id, user_id, place_id, job_type, status, attempts)
                VALUES (:id, :userId, :placeId, 'OPEN_CATALOG_ENRICH', 'PENDING', 0)
                """,
                Map.of("id", UUID.randomUUID(), "userId", USER_ID, "placeId", placeId));
    }

    private String jobStatusOf(UUID placeId) {
        return Objects.requireNonNull(
                jdbc.queryForObject(
                        "SELECT status FROM resolution_jobs WHERE place_id = :placeId",
                        Map.of("placeId", placeId),
                        String.class));
    }

    private @Nullable String jobOutcomeOf(UUID placeId) {
        return jdbc.queryForObject(
                "SELECT outcome FROM resolution_jobs WHERE place_id = :placeId",
                Map.of("placeId", placeId),
                String.class);
    }

    private CoordSource coordSourceOf(UUID placeId) {
        String value =
                Objects.requireNonNull(
                        jdbc.queryForObject(
                                "SELECT coord_source FROM places WHERE id = :id",
                                Map.of("id", placeId),
                                String.class));
        return CoordSource.valueOf(value);
    }
}
