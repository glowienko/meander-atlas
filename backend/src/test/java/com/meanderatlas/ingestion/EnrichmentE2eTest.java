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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.TestEnvironment;
import com.meanderatlas.atlas.AtlasPlaceView;
import com.meanderatlas.atlas.AtlasPlacesResponse;
import com.meanderatlas.atlas.adapter.web.dto.BoundarySeedResultView;
import com.meanderatlas.atlas.domain.boundaries.BoundaryTestData;
import com.meanderatlas.ingestion.application.RunStartupIngestionSweep;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.PlaceCategory;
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
import java.util.stream.Stream;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EnrichmentE2eTest implements PostgisContainer {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @TempDir static Path tempRoot;

    private static HttpServer mockApiServer;
    private static int mockPort;
    private static volatile boolean overpassTimedOut;
    private static volatile boolean overpassMirror1BadGateway;
    private static volatile boolean overpassMirror2BadGateway;
    private static volatile boolean geoapifyHasThePlace;
    private static final AtomicInteger OVERPASS_MIRROR_1_CALLS = new AtomicInteger();
    private static final AtomicInteger OVERPASS_MIRROR_2_CALLS = new AtomicInteger();
    private static final AtomicInteger GEOAPIFY_CALLS = new AtomicInteger();

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @Autowired private RunStartupIngestionSweep runStartupIngestionSweep;

    @BeforeAll
    static void startMockHttpServer() throws IOException {
        mockApiServer =
                HttpServer.create(
                        new InetSocketAddress(
                                InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), 0),
                        0);
        mockPort = mockApiServer.getAddress().getPort();
        mockApiServer.createContext("/overpass-mirror-1", EnrichmentE2eTest::handleOverpassMirror1);
        mockApiServer.createContext("/overpass-mirror-2", EnrichmentE2eTest::handleOverpassMirror2);
        mockApiServer.createContext("/photon", EnrichmentE2eTest::handlePhoton);
        mockApiServer.createContext("/geoapify", EnrichmentE2eTest::handleGeoapify);
        mockApiServer.createContext("/commons", EnrichmentE2eTest::handleCommons);
        mockApiServer.createContext("/wiki", EnrichmentE2eTest::handleWikipedia);
        mockApiServer.createContext("/wikidata", EnrichmentE2eTest::handleWikidata);
        mockApiServer.start();
    }

    @AfterAll
    static void stopMockHttpServer() {
        if (mockApiServer != null) {
            mockApiServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void registerEnrichmentProperties(DynamicPropertyRegistry registry) {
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

    @BeforeEach
    @AfterEach
    void cleanupDatabase() {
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

    @Test
    void rejectsInvalidLimitWithProblemDetailAndExecutesDryRunThenLiveEnrichment()
            throws IOException {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();

        Stream.of(0, 501)
                .forEach(limit ->
                        assertThatThrownBy(() ->
                                        client.post()
                                                .uri("/api/v1/imports/enrich?limit={limit}", limit)
                                                .retrieve()
                                                .toBodilessEntity())
                                .isInstanceOfSatisfying(
                                        HttpClientErrorException.BadRequest.class,
                                        ex ->
                                                assertThat(
                                                                Objects.requireNonNull(
                                                                                ex
                                                                                        .getResponseHeaders())
                                                                        .getContentType())
                                                        .isEqualTo(
                                                                MediaType
                                                                        .APPLICATION_PROBLEM_JSON)));

        BoundaryTestData.writePolandOnly(tempRoot.resolve("boundaries"));
        ResponseEntity<BoundarySeedResultView> seeded =
                client.post()
                        .uri("/api/v1/atlas/boundaries/seed")
                        .retrieve()
                        .toEntity(BoundarySeedResultView.class);
        assertThat(seeded.getStatusCode()).isEqualTo(HttpStatus.OK);

        UUID approxPlaceId =
                insertPlace(
                        "Wawel Royal Castle",
                        50.0480,
                        19.9280,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        UUID exactManualPlaceId =
                insertPlace("Cafe Camelot", 50.0630, 19.9390, "TAKEOUT", "MUSEUM", "MANUAL");
        insertEnrichJob(approxPlaceId);
        insertEnrichJob(exactManualPlaceId);

        UUID batchId = insertImportBatch();
        insertCoordinateLookupJob(
                batchId,
                "Sukiennice",
                "https://www.google.com/maps/search/?api=1&query=Sukiennice",
                "{\"title\":\"Sukiennice\",\"listName\":\"Want to go\"}");
        insertCoordinateLookupJob(
                batchId,
                "Dropped Pin",
                "https://www.google.com/maps/search/?api=1&query=0,0",
                "{\"title\":\"Dropped Pin\",\"listName\":\"Want to go\"}");

        ImportStatusView beforeStatus =
                client.get().uri("/api/v1/imports/status").retrieve().body(ImportStatusView.class);
        assertThat(beforeStatus).isNotNull();
        assertThat(beforeStatus.pendingCoordinateLookupCount()).isEqualTo(2);
        assertThat(beforeStatus.pendingEnrichmentCount()).isEqualTo(2);
        assertThat(beforeStatus.approximatePlaceCount()).isEqualTo(1);
        assertThat(beforeStatus.enrichedPlaceCount()).isZero();
        assertThat(beforeStatus.enrichmentRunning()).isTrue();

        EnrichmentBatchResultView dryRun =
                client.post()
                        .uri("/api/v1/imports/enrich?limit=20&dryRun=true")
                        .retrieve()
                        .body(EnrichmentBatchResultView.class);
        assertThat(dryRun).isNotNull();
        assertThat(dryRun.enabled()).isTrue();
        assertThat(dryRun.dryRun()).isTrue();
        assertThat(dryRun.claimedCount()).isEqualTo(4);
        assertThat(dryRun.matchedCount()).isEqualTo(3);
        assertThat(dryRun.upgradedCoordsCount()).isEqualTo(2);
        assertThat(dryRun.upgradedCategoryCount()).isEqualTo(2);
        assertThat(dryRun.photosAddedCount()).isEqualTo(1);
        assertThat(dryRun.skippedCount()).isEqualTo(1);
        assertThat(dryRun.remainingPendingCount()).isEqualTo(4);
        assertThat(placeColumns(approxPlaceId))
                .containsEntry("coord_source", "TAKEOUT_S2_APPROX")
                .containsEntry("category", "UNCATEGORIZED")
                .containsEntry("photo_url", null);
        assertThat(placeCount()).isEqualTo(2);
        assertThat(jobStates()).containsOnly("PENDING:0");

        EnrichmentBatchResultView live =
                client.post()
                        .uri("/api/v1/imports/enrich?limit=20&dryRun=false")
                        .retrieve()
                        .body(EnrichmentBatchResultView.class);
        assertThat(live).isNotNull();
        assertThat(live.enabled()).isTrue();
        assertThat(live.dryRun()).isFalse();
        assertThat(live.claimedCount()).isEqualTo(4);
        assertThat(live.matchedCount()).isEqualTo(3);
        assertThat(live.upgradedCoordsCount()).isEqualTo(2);
        assertThat(live.upgradedCategoryCount()).isEqualTo(2);
        assertThat(live.photosAddedCount()).isEqualTo(1);
        assertThat(live.skippedCount()).isEqualTo(1);
        assertThat(live.remainingPendingCount()).isZero();

        AtlasPlacesResponse placesResponse =
                client.get().uri("/api/v1/atlas/places").retrieve().body(AtlasPlacesResponse.class);
        assertThat(placesResponse).isNotNull();
        List<AtlasPlaceView> places = placesResponse.places();
        assertThat(places).hasSize(3);

        AtlasPlaceView wawel = findByName(places, "Wawel Royal Castle");
        assertThat(wawel.coordSource()).isEqualTo(CoordSource.OPEN_CATALOG);
        assertThat(wawel.lat()).isCloseTo(50.0541, within(1e-4));
        assertThat(wawel.lng()).isCloseTo(19.9355, within(1e-4));
        assertThat(wawel.category()).isEqualTo(PlaceCategory.LANDMARK);
        assertThat(wawel.categorySource()).isEqualTo(CategorySource.OPEN_CATALOG);
        assertThat(wawel.countryCode()).isEqualTo("PL");
        assertThat(wawel.admin1Code()).isEqualTo("PL-12");
        assertThat(wawel.cityName()).isEqualTo("Kraków");
        assertThat(wawel.photoUrl())
                .isEqualTo("https://upload.wikimedia.org/wikipedia/commons/thumb/w/Wawel.jpg");

        String openingHoursJson =
                jdbc.queryForObject(
                        "SELECT opening_hours_json::text FROM places WHERE id = :id",
                        Map.of("id", approxPlaceId),
                        String.class);
        assertThat(openingHoursJson).contains("Mo-Su 09:00-17:00");

        AtlasPlaceView camelot = findByName(places, "Cafe Camelot");
        assertThat(camelot.coordSource()).isEqualTo(CoordSource.TAKEOUT);
        assertThat(camelot.lat()).isCloseTo(50.0630, within(1e-4));
        assertThat(camelot.category()).isEqualTo(PlaceCategory.MUSEUM);
        assertThat(camelot.categorySource()).isEqualTo(CategorySource.MANUAL);
        assertThat(camelot.cityName()).isEqualTo("Kraków");

        AtlasPlaceView sukiennice = findByName(places, "Sukiennice");
        assertThat(sukiennice.coordSource()).isEqualTo(CoordSource.OPEN_CATALOG);
        assertThat(sukiennice.category()).isEqualTo(PlaceCategory.MUSEUM);
        assertThat(sukiennice.countryCode()).isEqualTo("PL");

        ImportStatusView afterStatus =
                client.get().uri("/api/v1/imports/status").retrieve().body(ImportStatusView.class);
        assertThat(afterStatus).isNotNull();
        assertThat(afterStatus.pendingCoordinateLookupCount()).isZero();
        assertThat(afterStatus.pendingEnrichmentCount()).isZero();
        assertThat(afterStatus.approximatePlaceCount()).isZero();
        assertThat(afterStatus.enrichedPlaceCount()).isEqualTo(3);
        assertThat(afterStatus.failedOrUnresolvableCount()).isEqualTo(1);
        assertThat(afterStatus.enrichmentRunning()).isFalse();
    }

    @Test
    void reclaimsInProgressJobsOnlyAfterTheLeaseExpires() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        insertInProgressEnrichJob(
                insertPlace("Stale Claim", 50.05, 19.93, "TAKEOUT", "UNCATEGORIZED", "HEURISTIC"),
                "16 minutes");
        insertInProgressEnrichJob(
                insertPlace("Fresh Claim", 50.06, 19.94, "TAKEOUT", "UNCATEGORIZED", "HEURISTIC"),
                "1 minute");

        EnrichmentBatchResultView result =
                client.post()
                        .uri("/api/v1/imports/enrich?limit=20&dryRun=true")
                        .retrieve()
                        .body(EnrichmentBatchResultView.class);

        assertThat(result).isNotNull();
        assertThat(result.claimedCount()).isEqualTo(1);
    }

    @Test
    void startupSweepMaterializesLegacyS2LookupAndAutoEnrichesInBackground()
            throws InterruptedException {
        UUID batchId = insertImportBatch();
        insertCoordinateLookupJob(
                batchId,
                "Wawel Royal Castle",
                "https://www.google.com/maps/place/Wawel/data=!4m2!3m1!1s0x47165b120455da67:0x20000077",
                "{\"title\":\"Wawel Royal Castle\",\"listName\":\"Want to go\"}");

        runStartupIngestionSweep.execute();

        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        long deadlineNanos = System.nanoTime() + java.time.Duration.ofSeconds(10).toNanos();
        ImportStatusView status = null;
        while (System.nanoTime() < deadlineNanos) {
            status =
                    client.get()
                            .uri("/api/v1/imports/status")
                            .retrieve()
                            .body(ImportStatusView.class);
            if (status != null
                    && !status.enrichmentRunning()
                    && status.pendingEnrichmentCount() == 0
                    && status.enrichedPlaceCount() >= 1) {
                break;
            }
            Thread.sleep(50);
        }

        assertThat(status).isNotNull();
        assertThat(status.pendingCoordinateLookupCount()).isZero();
        assertThat(status.pendingEnrichmentCount()).isZero();
        assertThat(status.enrichedPlaceCount()).isEqualTo(1);
    }

    @Test
    void requeuesTransportFailuresByDefaultAndNoMatchesOnlyOnRequest() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        UUID throttledPlaceId =
                insertPlace(
                        "Throttled Castle",
                        50.05,
                        19.93,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        UUID unmatchedPlaceId =
                insertPlace(
                        "Nowhere Spot",
                        50.06,
                        19.94,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        insertSkippedEnrichJob(
                throttledPlaceId, "TRANSPORT_FAILURE", "photon-anchored: I/O error on GET request");
        insertSkippedEnrichJob(unmatchedPlaceId, "NO_MATCH", "No confident match in Overpass");

        ImportStatusView before =
                client.get().uri("/api/v1/imports/status").retrieve().body(ImportStatusView.class);
        assertThat(before).isNotNull();
        assertThat(before.retryableFailureCount()).isEqualTo(1);
        assertThat(before.failedOrUnresolvableCount()).isEqualTo(1);

        ResolutionRetryView retried =
                client.post()
                        .uri("/api/v1/imports/enrichment/retry")
                        .retrieve()
                        .body(ResolutionRetryView.class);

        assertThat(retried).isNotNull();
        assertThat(retried.requeuedJobCount()).isEqualTo(1);
        assertThat(jobStates()).containsExactlyInAnyOrder("PENDING:0", "SKIPPED:3");
        ImportStatusView after =
                client.get().uri("/api/v1/imports/status").retrieve().body(ImportStatusView.class);
        assertThat(after).isNotNull();
        assertThat(after.retryableFailureCount()).isZero();
        assertThat(after.failedOrUnresolvableCount()).isEqualTo(1);
        assertThat(after.pendingEnrichmentCount()).isEqualTo(1);

        ResolutionRetryView rechecked =
                client.post()
                        .uri("/api/v1/imports/enrichment/retry?includeNoMatch=true")
                        .retrieve()
                        .body(ResolutionRetryView.class);
        assertThat(rechecked).isNotNull();
        assertThat(rechecked.requeuedJobCount()).isEqualTo(1);
        assertThat(jobStates()).containsExactlyInAnyOrder("PENDING:0", "PENDING:0");
    }

    @Test
    void countsRetryableTransportFailureSkipsOnlyAsRetryable() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        UUID throttledPlaceId =
                insertPlace(
                        "Throttled Castle",
                        50.05,
                        19.93,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        insertSkippedEnrichJob(
                throttledPlaceId,
                "TRANSPORT_FAILURE",
                "overpass-anchored: Overpass remark indicates error: runtime error: Query timed out");

        ImportStatusView status =
                client.get().uri("/api/v1/imports/status").retrieve().body(ImportStatusView.class);

        assertThat(status).isNotNull();
        assertThat(status.retryableFailureCount()).isEqualTo(1);
        assertThat(status.failedOrUnresolvableCount()).isZero();
    }

    @Test
    void countsUnresolvableSkipsOnlyAsFailedOrUnresolvable() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        UUID unmatchedPlaceId =
                insertPlace(
                        "Nowhere Spot",
                        50.06,
                        19.94,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        insertSkippedEnrichJob(unmatchedPlaceId, "NO_MATCH", "No confident match in Overpass");

        ImportStatusView status =
                client.get().uri("/api/v1/imports/status").retrieve().body(ImportStatusView.class);

        assertThat(status).isNotNull();
        assertThat(status.retryableFailureCount()).isZero();
        assertThat(status.failedOrUnresolvableCount()).isEqualTo(1);
    }

    @Test
    void retriesAnchoredJobsWhenOverpassReportsATimeoutRemark() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        UUID placeId =
                insertPlace(
                        "Timeout Castle",
                        50.05,
                        19.93,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        insertEnrichJob(placeId);
        overpassTimedOut = true;

        EnrichmentBatchResultView firstAttempt =
                client.post()
                        .uri("/api/v1/imports/enrich?limit=20&dryRun=false")
                        .retrieve()
                        .body(EnrichmentBatchResultView.class);
        assertThat(firstAttempt).isNotNull();
        assertThat(firstAttempt.failedCount()).isEqualTo(1);
        assertThat(jobOutcomeOf(placeId)).isEqualTo("TRANSPORT_FAILURE");
        assertThat(OVERPASS_MIRROR_1_CALLS.get()).isEqualTo(1);
        assertThat(OVERPASS_MIRROR_2_CALLS.get()).isEqualTo(1);

        jdbc.update(
                "UPDATE resolution_jobs SET next_run_at = now() WHERE user_id = :userId",
                Map.of("userId", USER_ID));
        client.post()
                .uri("/api/v1/imports/enrich?limit=20&dryRun=false")
                .retrieve()
                .toBodilessEntity();

        assertThat(jobStatusOf(placeId)).isEqualTo("SKIPPED");
        assertThat(jobOutcomeOf(placeId)).isEqualTo("TRANSPORT_FAILURE");

        ImportStatusView status =
                client.get().uri("/api/v1/imports/status").retrieve().body(ImportStatusView.class);
        assertThat(status).isNotNull();
        assertThat(status.retryableFailureCount()).isEqualTo(1);
        assertThat(status.failedOrUnresolvableCount()).isZero();

        ResolutionRetryView retried =
                client.post()
                        .uri("/api/v1/imports/enrichment/retry")
                        .retrieve()
                        .body(ResolutionRetryView.class);
        assertThat(retried).isNotNull();
        assertThat(retried.requeuedJobCount()).isEqualTo(1);
    }

    @Test
    void failsOverToSecondOverpassMirrorAndResolvesGeosearchPhotoWithoutWikiTags() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        UUID barbakanId =
                insertPlace(
                        "Kraków Barbican",
                        50.0650,
                        19.9410,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        insertEnrichJob(barbakanId);
        overpassMirror1BadGateway = true;

        EnrichmentBatchResultView result =
                client.post()
                        .uri("/api/v1/imports/enrich?limit=10&dryRun=false")
                        .retrieve()
                        .body(EnrichmentBatchResultView.class);

        assertThat(result).isNotNull();
        assertThat(result.matchedCount()).isEqualTo(1);
        assertThat(result.photosAddedCount()).isEqualTo(1);
        assertThat(result.failedCount()).isZero();
        assertThat(OVERPASS_MIRROR_1_CALLS.get()).isEqualTo(1);
        assertThat(OVERPASS_MIRROR_2_CALLS.get()).isEqualTo(1);

        AtlasPlacesResponse placesResponse =
                client.get().uri("/api/v1/atlas/places").retrieve().body(AtlasPlacesResponse.class);
        assertThat(placesResponse).isNotNull();
        AtlasPlaceView barbakan = findByName(placesResponse.places(), "Kraków Barbican");
        assertThat(barbakan.coordSource()).isEqualTo(CoordSource.OPEN_CATALOG);
        assertThat(barbakan.category()).isEqualTo(PlaceCategory.LANDMARK);
        assertThat(barbakan.cityName()).isEqualTo("Kraków");
        assertThat(barbakan.photoUrl()).isEqualTo(BARBAKAN_THUMB_URL);
    }

    @Test
    void fallsBackToGeoapifyWhenEveryOverpassMirrorIsUnavailable() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        UUID placeId =
                insertPlace(
                        "Wawel Royal Castle",
                        50.0540,
                        19.9354,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        insertEnrichJob(placeId);
        overpassMirror1BadGateway = true;
        overpassMirror2BadGateway = true;
        geoapifyHasThePlace = true;

        EnrichmentBatchResultView result =
                client.post()
                        .uri("/api/v1/imports/enrich?limit=10&dryRun=false")
                        .retrieve()
                        .body(EnrichmentBatchResultView.class);

        assertThat(result).isNotNull();
        assertThat(result.matchedCount()).isEqualTo(1);
        assertThat(result.failedCount()).isZero();
        assertThat(result.skippedCount()).isZero();
        assertThat(GEOAPIFY_CALLS.get()).isEqualTo(1);
        assertThat(OVERPASS_MIRROR_1_CALLS.get()).isEqualTo(1);
        assertThat(OVERPASS_MIRROR_2_CALLS.get()).isEqualTo(1);
        assertThat(jobStatusOf(placeId)).isEqualTo("COMPLETED");

        Map<String, @Nullable Object> row =
                jdbc.queryForMap(
                        """
                        SELECT coord_source, category, category_source, city_name,
                               opening_hours_json::text AS opening_hours
                        FROM places WHERE id = :id
                        """,
                        Map.of("id", placeId));
        assertThat(row)
                .containsEntry("coord_source", "OPEN_CATALOG")
                .containsEntry("category", "LANDMARK")
                .containsEntry("category_source", "OPEN_CATALOG")
                .containsEntry("city_name", "Kraków");
        assertThat(Objects.requireNonNull((String) row.get("opening_hours")))
                .contains("Mo-Su 09:00-17:00");

        AtlasPlacesResponse placesResponse =
                client.get().uri("/api/v1/atlas/places").retrieve().body(AtlasPlacesResponse.class);
        assertThat(placesResponse).isNotNull();
        AtlasPlaceView wawel = findByName(placesResponse.places(), "Wawel Royal Castle");
        assertThat(wawel.coordSource()).isEqualTo(CoordSource.OPEN_CATALOG);
        assertThat(wawel.lat()).isCloseTo(50.0541, within(1e-4));
        assertThat(wawel.lng()).isCloseTo(19.9355, within(1e-4));
        assertThat(wawel.category()).isEqualTo(PlaceCategory.LANDMARK);
        assertThat(wawel.categorySource()).isEqualTo(CategorySource.OPEN_CATALOG);
        assertThat(wawel.cityName()).isEqualTo("Kraków");
    }

    @Nullable String jobOutcomeOf(UUID placeId) {
        return jdbc.queryForObject(
                "SELECT outcome FROM resolution_jobs WHERE place_id = :placeId",
                Map.of("placeId", placeId),
                String.class);
    }

    @Nullable String jobStatusOf(UUID placeId) {
        return jdbc.queryForObject(
                "SELECT status FROM resolution_jobs WHERE place_id = :placeId",
                Map.of("placeId", placeId),
                String.class);
    }

    private void insertSkippedEnrichJob(UUID placeId, String outcome, String reason) {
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

    private Map<String, @Nullable Object> placeColumns(UUID placeId) {
        return jdbc.queryForMap(
                "SELECT coord_source, category, photo_url FROM places WHERE id = :id",
                Map.of("id", placeId));
    }

    private int placeCount() {
        return Objects.requireNonNull(
                jdbc.queryForObject(
                        "SELECT count(*) FROM places WHERE user_id = :userId",
                        Map.of("userId", USER_ID),
                        Integer.class));
    }

    private List<@Nullable String> jobStates() {
        return jdbc.queryForList(
                "SELECT status || ':' || attempts FROM resolution_jobs WHERE user_id = :userId",
                Map.of("userId", USER_ID),
                String.class);
    }

    private void insertInProgressEnrichJob(UUID placeId, String claimedAgo) {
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

    private UUID insertPlace(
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

    private void insertEnrichJob(UUID placeId) {
        jdbc.update(
                """
                INSERT INTO resolution_jobs (id, user_id, place_id, job_type, status, attempts)
                VALUES (:id, :userId, :placeId, 'OPEN_CATALOG_ENRICH', 'PENDING', 0)
                """,
                Map.of("id", UUID.randomUUID(), "userId", USER_ID, "placeId", placeId));
    }

    private UUID insertImportBatch() {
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

    private void insertCoordinateLookupJob(
            UUID batchId, String title, String url, String payloadJson) {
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

    private static AtlasPlaceView findByName(List<AtlasPlaceView> places, String name) {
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
