package com.meanderatlas.ingestion.adapter.http;

import static com.meanderatlas.ingestion.OpenCatalogTestData.OVERPASS_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.USER_AGENT;
import static com.meanderatlas.ingestion.OpenCatalogTestData.anchoredTarget;
import static com.meanderatlas.ingestion.OpenCatalogTestData.overpassNode;
import static com.meanderatlas.ingestion.OpenCatalogTestData.overpassResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.overpassWay;
import static com.meanderatlas.ingestion.OpenCatalogTestData.properties;
import static com.meanderatlas.ingestion.OpenCatalogTestData.propertiesWithOverpass;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.meanderatlas.ingestion.adapter.http.OpenDataHttp.OpenDataResponseException;
import com.meanderatlas.ingestion.adapter.http.OpenDataHttp.RateLimitedException;
import com.meanderatlas.ingestion.application.EnrichmentProperties;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.AnchoredEnrichmentTarget;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentProvider;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.OpenPoiCandidate;
import com.meanderatlas.shared.CoordSource;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

class OverpassPoiClientTest {

    private static final String MIRROR_1 = "https://mirror1.example/api/interpreter";
    private static final String MIRROR_2 = "https://mirror2.example/api/interpreter";
    private static final String MIRROR_3 = "https://mirror3.example/api/interpreter";

    @Test
    void partitionsIntoSpatialCellsAtTheConfiguredClauseLimitAndParsesNodesAndWayCenters() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OverpassPoiClient client =
                new OverpassPoiClient(builder, properties(), unrestrictedBudget());

        AnchoredEnrichmentTarget krakow =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        AnchoredEnrichmentTarget warsaw =
                anchoredTarget("Lazienki", 52.2151, 21.0358, CoordSource.TAKEOUT_S2_APPROX, "PL");
        AnchoredEnrichmentTarget krakow2 =
                anchoredTarget("Sukiennice", 50.0617, 19.9373, CoordSource.TAKEOUT, "PL");

        List<List<AnchoredEnrichmentTarget>> batches =
                client.partitionIntoBatches(List.of(krakow, warsaw, krakow2));
        assertThat(batches).hasSize(2);
        assertThat(batches.get(0)).containsExactly(krakow, krakow2);
        assertThat(batches.get(1)).containsExactly(warsaw);

        List<AnchoredEnrichmentTarget> sixInSameCell =
                IntStream.range(0, 6)
                        .mapToObj(i ->
                                anchoredTarget(
                                        "Spot " + i,
                                        50.05 + i * 0.001,
                                        19.93,
                                        CoordSource.TAKEOUT,
                                        "PL"))
                        .toList();
        List<List<AnchoredEnrichmentTarget>> chunked = client.partitionIntoBatches(sixInSameCell);
        assertThat(chunked).hasSize(1);
        assertThat(chunked.getFirst()).hasSize(6);

        List<AnchoredEnrichmentTarget> twentyInSameCell =
                IntStream.range(0, 20)
                        .mapToObj(i ->
                                anchoredTarget(
                                        "Spot " + i,
                                        51.05 + i * 0.001,
                                        20.93,
                                        CoordSource.TAKEOUT,
                                        "PL"))
                        .toList();
        List<List<AnchoredEnrichmentTarget>> configuredLimit =
                client.partitionIntoBatches(twentyInSameCell);
        assertThat(configuredLimit).hasSize(2);
        assertThat(configuredLimit.get(0)).hasSize(10);
        assertThat(configuredLimit.get(1)).hasSize(10);

        String ql = OverpassPoiClient.buildOverpassQuery(List.of(krakow, warsaw));
        assertThat(ql).contains("around:600,50.054000,19.935400");
        assertThat(ql).contains("around:2500,52.215100,21.035800");

        server.expect(requestTo(OVERPASS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.USER_AGENT, USER_AGENT))
                .andRespond(
                        withSuccess(
                                overpassResponse(
                                        overpassWay(
                                                12345,
                                                50.05405,
                                                19.93541,
                                                Map.of(
                                                        "name", "Zamek Królewski na Wawelu",
                                                        "name:en", "Wawel Royal Castle",
                                                        "historic", "castle",
                                                        "addr:city", "Kraków",
                                                        "opening_hours", "Mo-Su 09:00-17:00")),
                                        overpassNode(
                                                999,
                                                50.0617,
                                                19.9373,
                                                Map.of(
                                                        "name", "Sukiennice",
                                                        "tourism", "museum",
                                                        "addr:town", "Kraków"))),
                                MediaType.APPLICATION_JSON));

        List<OpenPoiCandidate> candidates = client.fetchBatch(batches.get(0));
        server.verify();

        assertThat(candidates).hasSize(2);
        assertThat(candidates.get(0).osmId()).isEqualTo("way/12345");
        assertThat(candidates.get(0).cityName()).isEqualTo("Kraków");
        assertThat(candidates.get(0).openingHoursRaw()).isEqualTo("Mo-Su 09:00-17:00");
        assertThat(candidates.get(1).osmId()).isEqualTo("node/999");
        assertThat(candidates.get(1).tags()).containsEntry("tourism", "museum");
    }

    @Test
    void rejectsTimeoutRemarkBlankOrMalformedResponsesAndMapsFinal429ToRateLimited() {
        assertThatThrownBy(() ->
                        OverpassPoiClient.parseResponse(
                                OpenDataHttp.readTree(
                                        "{\"elements\":[],\"remark\":\"runtime error: Query timed out\"}")))
                .isInstanceOf(OpenDataResponseException.class);
        assertThatThrownBy(() -> OverpassPoiClient.parseResponse(OpenDataHttp.readTree("")))
                .isInstanceOf(OpenDataResponseException.class);
        assertThatThrownBy(() -> OpenDataHttp.readTree("{not-json"))
                .isInstanceOf(OpenDataResponseException.class);
        assertThat(OverpassPoiClient.parseResponse(OpenDataHttp.readTree(overpassResponse())))
                .isEmpty();

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OverpassPoiClient client =
                new OverpassPoiClient(builder, properties(), unrestrictedBudget());
        server.expect(requestTo(OVERPASS_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        AnchoredEnrichmentTarget target =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, null);
        assertThatThrownBy(() -> client.fetchBatch(List.of(target)))
                .isInstanceOfSatisfying(
                        RateLimitedException.class,
                        ex -> assertThat(ex.provider()).isEqualTo(EnrichmentProvider.OVERPASS));
        server.verify();
    }

    @Test
    void rotatesAtMostOncePerMirrorOnFailoverErrorsAndDefersWhenAllReturn429() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        EnrichmentProperties mirrorProps =
                propertiesWithOverpass(
                        "", MIRROR_1 + ", " + MIRROR_2 + ", " + MIRROR_3 + ", " + MIRROR_1, 0, 0);
        assertThat(mirrorProps.resolvedOverpassEndpoints())
                .containsExactly(MIRROR_1, MIRROR_2, MIRROR_3);
        assertThat(
                        propertiesWithOverpass(OVERPASS_URL, MIRROR_1 + "," + MIRROR_2, 0, 0)
                                .resolvedOverpassEndpoints())
                .containsExactly(OVERPASS_URL);
        assertThat(propertiesWithOverpass("", " , ", 0, 0).resolvedOverpassEndpoints())
                .containsExactly(EnrichmentProperties.DEFAULT_OVERPASS_URL);

        OverpassPoiClient client =
                new OverpassPoiClient(builder, mirrorProps, unrestrictedBudget());
        AnchoredEnrichmentTarget target =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");

        server.expect(requestTo(MIRROR_1)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        server.expect(requestTo(MIRROR_2)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(MIRROR_3))
                .andRespond(
                        withSuccess(
                                overpassResponse(
                                        overpassNode(
                                                7,
                                                50.0540,
                                                19.9354,
                                                Map.of("name", "Wawel", "historic", "castle"))),
                                MediaType.APPLICATION_JSON));

        List<OpenPoiCandidate> recovered = client.fetchBatch(List.of(target));
        server.verify();
        server.reset();
        assertThat(recovered).hasSize(1);
        assertThat(recovered.getFirst().osmId()).isEqualTo("node/7");

        server.expect(requestTo(MIRROR_1)).andRespond(withException(new IOException("reset")));
        server.expect(requestTo(MIRROR_2)).andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        server.expect(requestTo(MIRROR_3))
                .andRespond(withSuccess(overpassResponse(), MediaType.APPLICATION_JSON));
        assertThat(client.fetchBatch(List.of(target))).isEmpty();
        server.verify();
        server.reset();

        server.expect(requestTo(MIRROR_1)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        server.expect(requestTo(MIRROR_2))
                .andRespond(
                        withSuccess(
                                overpassResponse(
                                        overpassNode(
                                                8,
                                                50.0540,
                                                19.9354,
                                                Map.of("name", "Wawel", "historic", "castle"))),
                                MediaType.APPLICATION_JSON));
        assertThat(client.fetchBatch(List.of(target))).hasSize(1);
        server.verify();
        server.reset();

        server.expect(requestTo(MIRROR_1)).andRespond(withStatus(HttpStatus.BAD_REQUEST));
        server.expect(requestTo(MIRROR_2))
                .andRespond(
                        withSuccess(
                                overpassResponse(
                                        overpassNode(
                                                9,
                                                50.0540,
                                                19.9354,
                                                Map.of("name", "Wawel", "historic", "castle"))),
                                MediaType.APPLICATION_JSON));
        assertThat(client.fetchBatch(List.of(target))).hasSize(1);
        server.verify();
        server.reset();

        server.expect(requestTo(MIRROR_1)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(MIRROR_2)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(MIRROR_3)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThatThrownBy(() -> client.fetchBatch(List.of(target)))
                .isInstanceOfSatisfying(
                        RateLimitedException.class,
                        ex -> assertThat(ex.provider()).isEqualTo(EnrichmentProvider.OVERPASS));
        server.verify();
        server.reset();

        server.expect(requestTo(MIRROR_1)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        server.expect(requestTo(MIRROR_2)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        server.expect(requestTo(MIRROR_3)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> client.fetchBatch(List.of(target)))
                .isInstanceOf(HttpServerErrorException.ServiceUnavailable.class);
        server.verify();
    }

    @Test
    void refusesToSpendMoreThanOneRequestPerBudgetInterval() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RequestIntervalBudget budget =
                new RequestIntervalBudget(Clock.systemUTC(), Duration.ofMinutes(10));
        OverpassPoiClient client = new OverpassPoiClient(builder, properties(), budget);
        AnchoredEnrichmentTarget target =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");

        server.expect(requestTo(OVERPASS_URL))
                .andRespond(withSuccess(overpassResponse(), MediaType.APPLICATION_JSON));

        assertThat(client.fetchBatch(List.of(target))).isEmpty();
        server.verify();
        assertThatThrownBy(() -> client.fetchBatch(List.of(target)))
                .isInstanceOfSatisfying(
                        RateLimitedException.class,
                        ex -> assertThat(ex.provider()).isEqualTo(EnrichmentProvider.OVERPASS));
    }

    private static RequestIntervalBudget unrestrictedBudget() {
        return new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO);
    }
}
