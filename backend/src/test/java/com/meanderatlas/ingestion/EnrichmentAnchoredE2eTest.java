package com.meanderatlas.ingestion;

import static com.meanderatlas.ingestion.OpenCatalogTestData.BARBAKAN_THUMB_URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.TestEnvironment;
import com.meanderatlas.atlas.AtlasPlaceView;
import com.meanderatlas.atlas.AtlasPlacesResponse;
import com.meanderatlas.atlas.adapter.web.dto.BoundarySeedResultView;
import com.meanderatlas.atlas.domain.boundaries.BoundaryTestData;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.PlaceCategory;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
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
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EnrichmentAnchoredE2eTest implements PostgisContainer {

    @TempDir static Path tempRoot;

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @BeforeAll
    static void startMockHttpServer() throws IOException {
        EnrichmentE2eSupport.startMockHttpServer();
    }

    @AfterAll
    static void stopMockHttpServer() {
        EnrichmentE2eSupport.stopMockHttpServer();
    }

    @DynamicPropertySource
    static void registerEnrichmentProperties(DynamicPropertyRegistry registry) {
        EnrichmentE2eSupport.registerEnrichmentProperties(registry, tempRoot);
    }

    @BeforeEach
    @AfterEach
    void cleanupDatabase() {
        EnrichmentE2eSupport.cleanupDatabase(jdbc);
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
                EnrichmentE2eSupport.insertPlace(
                        jdbc,
                        "Wawel Royal Castle",
                        50.0480,
                        19.9280,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        UUID exactManualPlaceId =
                EnrichmentE2eSupport.insertPlace(
                        jdbc, "Cafe Camelot", 50.0630, 19.9390, "TAKEOUT", "MUSEUM", "MANUAL");
        EnrichmentE2eSupport.insertEnrichJob(jdbc, approxPlaceId);
        EnrichmentE2eSupport.insertEnrichJob(jdbc, exactManualPlaceId);

        UUID batchId = EnrichmentE2eSupport.insertImportBatch(jdbc);
        EnrichmentE2eSupport.insertCoordinateLookupJob(
                jdbc,
                batchId,
                "Sukiennice",
                "https://www.google.com/maps/search/?api=1&query=Sukiennice",
                "{\"title\":\"Sukiennice\",\"listName\":\"Want to go\"}");
        EnrichmentE2eSupport.insertCoordinateLookupJob(
                jdbc,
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
        assertThat(EnrichmentE2eSupport.placeColumns(jdbc, approxPlaceId))
                .containsEntry("coord_source", "TAKEOUT_S2_APPROX")
                .containsEntry("category", "UNCATEGORIZED")
                .containsEntry("photo_url", null);
        assertThat(EnrichmentE2eSupport.placeCount(jdbc)).isEqualTo(2);
        assertThat(EnrichmentE2eSupport.jobStates(jdbc)).containsOnly("PENDING:0");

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

        AtlasPlaceView wawel = EnrichmentE2eSupport.findByName(places, "Wawel Royal Castle");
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

        AtlasPlaceView camelot = EnrichmentE2eSupport.findByName(places, "Cafe Camelot");
        assertThat(camelot.coordSource()).isEqualTo(CoordSource.TAKEOUT);
        assertThat(camelot.lat()).isCloseTo(50.0630, within(1e-4));
        assertThat(camelot.category()).isEqualTo(PlaceCategory.MUSEUM);
        assertThat(camelot.categorySource()).isEqualTo(CategorySource.MANUAL);
        assertThat(camelot.cityName()).isEqualTo("Kraków");

        AtlasPlaceView sukiennice = EnrichmentE2eSupport.findByName(places, "Sukiennice");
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
        EnrichmentE2eSupport.insertInProgressEnrichJob(
                jdbc,
                EnrichmentE2eSupport.insertPlace(
                        jdbc, "Stale Claim", 50.05, 19.93, "TAKEOUT", "UNCATEGORIZED", "HEURISTIC"),
                "16 minutes");
        EnrichmentE2eSupport.insertInProgressEnrichJob(
                jdbc,
                EnrichmentE2eSupport.insertPlace(
                        jdbc, "Fresh Claim", 50.06, 19.94, "TAKEOUT", "UNCATEGORIZED", "HEURISTIC"),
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
    void retriesAnchoredJobsWhenOverpassReportsATimeoutRemark() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        UUID placeId =
                EnrichmentE2eSupport.insertPlace(
                        jdbc,
                        "Timeout Castle",
                        50.05,
                        19.93,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        EnrichmentE2eSupport.insertEnrichJob(jdbc, placeId);
        EnrichmentE2eSupport.overpassTimedOut = true;

        EnrichmentBatchResultView firstAttempt =
                client.post()
                        .uri("/api/v1/imports/enrich?limit=20&dryRun=false")
                        .retrieve()
                        .body(EnrichmentBatchResultView.class);
        assertThat(firstAttempt).isNotNull();
        assertThat(firstAttempt.failedCount()).isEqualTo(1);
        assertThat(EnrichmentE2eSupport.jobOutcomeOf(jdbc, placeId)).isEqualTo("TRANSPORT_FAILURE");
        assertThat(EnrichmentE2eSupport.OVERPASS_MIRROR_1_CALLS.get()).isEqualTo(1);
        assertThat(EnrichmentE2eSupport.OVERPASS_MIRROR_2_CALLS.get()).isEqualTo(1);

        jdbc.update(
                "UPDATE resolution_jobs SET next_run_at = now() WHERE user_id = :userId",
                Map.of("userId", EnrichmentE2eSupport.USER_ID));
        client.post()
                .uri("/api/v1/imports/enrich?limit=20&dryRun=false")
                .retrieve()
                .toBodilessEntity();

        assertThat(EnrichmentE2eSupport.jobStatusOf(jdbc, placeId)).isEqualTo("SKIPPED");
        assertThat(EnrichmentE2eSupport.jobOutcomeOf(jdbc, placeId)).isEqualTo("TRANSPORT_FAILURE");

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
                EnrichmentE2eSupport.insertPlace(
                        jdbc,
                        "Kraków Barbican",
                        50.0650,
                        19.9410,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        EnrichmentE2eSupport.insertEnrichJob(jdbc, barbakanId);
        EnrichmentE2eSupport.overpassMirror1BadGateway = true;

        EnrichmentBatchResultView result =
                client.post()
                        .uri("/api/v1/imports/enrich?limit=10&dryRun=false")
                        .retrieve()
                        .body(EnrichmentBatchResultView.class);

        assertThat(result).isNotNull();
        assertThat(result.matchedCount()).isEqualTo(1);
        assertThat(result.photosAddedCount()).isEqualTo(1);
        assertThat(result.failedCount()).isZero();
        assertThat(EnrichmentE2eSupport.OVERPASS_MIRROR_1_CALLS.get()).isEqualTo(1);
        assertThat(EnrichmentE2eSupport.OVERPASS_MIRROR_2_CALLS.get()).isEqualTo(1);

        AtlasPlacesResponse placesResponse =
                client.get().uri("/api/v1/atlas/places").retrieve().body(AtlasPlacesResponse.class);
        assertThat(placesResponse).isNotNull();
        AtlasPlaceView barbakan =
                EnrichmentE2eSupport.findByName(placesResponse.places(), "Kraków Barbican");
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
                EnrichmentE2eSupport.insertPlace(
                        jdbc,
                        "Wawel Royal Castle",
                        50.0540,
                        19.9354,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        EnrichmentE2eSupport.insertEnrichJob(jdbc, placeId);
        EnrichmentE2eSupport.overpassMirror1BadGateway = true;
        EnrichmentE2eSupport.overpassMirror2BadGateway = true;
        EnrichmentE2eSupport.geoapifyHasThePlace = true;

        EnrichmentBatchResultView result =
                client.post()
                        .uri("/api/v1/imports/enrich?limit=10&dryRun=false")
                        .retrieve()
                        .body(EnrichmentBatchResultView.class);

        assertThat(result).isNotNull();
        assertThat(result.matchedCount()).isEqualTo(1);
        assertThat(result.failedCount()).isZero();
        assertThat(result.skippedCount()).isZero();
        assertThat(EnrichmentE2eSupport.GEOAPIFY_CALLS.get()).isEqualTo(1);
        assertThat(EnrichmentE2eSupport.OVERPASS_MIRROR_1_CALLS.get()).isEqualTo(1);
        assertThat(EnrichmentE2eSupport.OVERPASS_MIRROR_2_CALLS.get()).isEqualTo(1);
        assertThat(EnrichmentE2eSupport.jobStatusOf(jdbc, placeId)).isEqualTo("COMPLETED");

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
        AtlasPlaceView wawel =
                EnrichmentE2eSupport.findByName(placesResponse.places(), "Wawel Royal Castle");
        assertThat(wawel.coordSource()).isEqualTo(CoordSource.OPEN_CATALOG);
        assertThat(wawel.lat()).isCloseTo(50.0541, within(1e-4));
        assertThat(wawel.lng()).isCloseTo(19.9355, within(1e-4));
        assertThat(wawel.category()).isEqualTo(PlaceCategory.LANDMARK);
        assertThat(wawel.categorySource()).isEqualTo(CategorySource.OPEN_CATALOG);
        assertThat(wawel.cityName()).isEqualTo("Kraków");
    }
}
