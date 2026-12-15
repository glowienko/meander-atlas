package com.meanderatlas.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.TestEnvironment;
import com.meanderatlas.ingestion.application.RunStartupIngestionSweep;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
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
class EnrichmentUnanchoredAndRetryE2eTest implements PostgisContainer {

    @TempDir static Path tempRoot;

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @Autowired private RunStartupIngestionSweep runStartupIngestionSweep;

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
    void startupSweepMaterializesLegacyS2LookupAndAutoEnrichesInBackground()
            throws InterruptedException {
        UUID batchId = EnrichmentE2eSupport.insertImportBatch(jdbc);
        EnrichmentE2eSupport.insertCoordinateLookupJob(
                jdbc,
                batchId,
                "Wawel Royal Castle",
                "https://www.google.com/maps/place/Wawel/data=!4m2!3m1!1s0x47165b120455da67:0x20000077",
                "{\"title\":\"Wawel Royal Castle\",\"listName\":\"Want to go\"}");

        runStartupIngestionSweep.execute();

        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        ImportStatusView status =
                await().atMost(Duration.ofSeconds(10))
                        .until(
                                () ->
                                        client.get()
                                                .uri("/api/v1/imports/status")
                                                .retrieve()
                                                .body(ImportStatusView.class),
                                current ->
                                        current != null
                                                && !current.enrichmentRunning()
                                                && current.pendingEnrichmentCount() == 0
                                                && current.enrichedPlaceCount() >= 1);

        assertThat(status.pendingCoordinateLookupCount()).isZero();
        assertThat(status.pendingEnrichmentCount()).isZero();
        assertThat(status.enrichedPlaceCount()).isEqualTo(1);
    }

    @Test
    void requeuesTransportFailuresByDefaultAndNoMatchesOnlyOnRequest() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        UUID throttledPlaceId =
                EnrichmentE2eSupport.insertPlace(
                        jdbc,
                        "Throttled Castle",
                        50.05,
                        19.93,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        UUID unmatchedPlaceId =
                EnrichmentE2eSupport.insertPlace(
                        jdbc,
                        "Nowhere Spot",
                        50.06,
                        19.94,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        EnrichmentE2eSupport.insertSkippedEnrichJob(
                jdbc,
                throttledPlaceId,
                "TRANSPORT_FAILURE",
                "photon-anchored: I/O error on GET request");
        EnrichmentE2eSupport.insertSkippedEnrichJob(
                jdbc, unmatchedPlaceId, "NO_MATCH", "No confident match in Overpass");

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
        assertThat(EnrichmentE2eSupport.jobStates(jdbc))
                .containsExactlyInAnyOrder("PENDING:0", "SKIPPED:3");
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
        assertThat(EnrichmentE2eSupport.jobStates(jdbc))
                .containsExactlyInAnyOrder("PENDING:0", "PENDING:0");
    }

    @Test
    void countsRetryableTransportFailureSkipsOnlyAsRetryable() {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        UUID throttledPlaceId =
                EnrichmentE2eSupport.insertPlace(
                        jdbc,
                        "Throttled Castle",
                        50.05,
                        19.93,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        EnrichmentE2eSupport.insertSkippedEnrichJob(
                jdbc,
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
                EnrichmentE2eSupport.insertPlace(
                        jdbc,
                        "Nowhere Spot",
                        50.06,
                        19.94,
                        "TAKEOUT_S2_APPROX",
                        "UNCATEGORIZED",
                        "HEURISTIC");
        EnrichmentE2eSupport.insertSkippedEnrichJob(
                jdbc, unmatchedPlaceId, "NO_MATCH", "No confident match in Overpass");

        ImportStatusView status =
                client.get().uri("/api/v1/imports/status").retrieve().body(ImportStatusView.class);

        assertThat(status).isNotNull();
        assertThat(status.retryableFailureCount()).isZero();
        assertThat(status.failedOrUnresolvableCount()).isEqualTo(1);
    }
}
