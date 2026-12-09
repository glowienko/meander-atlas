package com.meanderatlas.ingestion.adapter.http;

import static com.meanderatlas.ingestion.OpenCatalogTestData.GEOAPIFY_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyFeature;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyPoi;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyPoiWithDatasource;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyPoiWithHours;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.propertiesWithGeoapify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.meanderatlas.ingestion.adapter.http.OpenDataHttp.OpenDataResponseException;
import com.meanderatlas.ingestion.adapter.http.OpenDataHttp.RateLimitedException;
import com.meanderatlas.ingestion.domain.enrichment.GeoapifyCategoryMapper;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentProvider;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.OpenPoiCandidate;
import com.meanderatlas.shared.GeoPoint;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

class GeoapifyPoiClientTest {

    private static final String EXPECTED_QUERY =
            GEOAPIFY_URL
                    + "?name=Wawel%20Royal%20Castle"
                    + "&filter=circle:19.935400,50.054000,600"
                    + "&bias=proximity:19.935400,50.054000"
                    + "&limit=5";

    @Test
    void queriesByNameAndAnchorAndNormalizesGeoapifyFeatures() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GeoapifyPoiClient client =
                new GeoapifyPoiClient(builder, propertiesWithGeoapify("test-key"), unrestricted());
        server.expect(requestTo(EXPECTED_QUERY))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("x-api-key", "test-key"))
                .andRespond(
                        withSuccess(
                                geoapifyResponse(
                                        List.of(
                                                geoapifyFeature(
                                                        geoapifyPoiWithHours(
                                                                "Wawel Royal Castle",
                                                                "Kraków",
                                                                "PL",
                                                                50.0541,
                                                                19.9355,
                                                                List.of("tourism.attraction"),
                                                                "Mo-Su 09:00-17:00")),
                                                geoapifyFeature(
                                                        geoapifyPoiWithDatasource(
                                                                "Wawel Dragon",
                                                                "Kraków",
                                                                "PL",
                                                                50.0543,
                                                                19.9350,
                                                                List.of("tourism.sights.castle"),
                                                                Map.of(
                                                                        "sourcename",
                                                                        "openstreetmap",
                                                                        "license",
                                                                        "ODbL"))),
                                                geoapifyFeature(
                                                        geoapifyPoi(
                                                                "Missing Coordinates",
                                                                "Kraków",
                                                                "PL",
                                                                95.0,
                                                                19.9355,
                                                                List.of("tourism.attraction"))),
                                                geoapifyFeature(Map.of("name", "  ")))),
                                MediaType.APPLICATION_JSON));

        List<OpenPoiCandidate> candidates =
                client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0);
        server.verify();

        assertThat(candidates).hasSize(2);
        OpenPoiCandidate wawel = candidates.getFirst();
        assertThat(wawel.osmId()).isNull();
        assertThat(wawel.name()).isEqualTo("Wawel Royal Castle");
        assertThat(wawel.coordinates().latitude()).isCloseTo(50.0541, within(1e-6));
        assertThat(wawel.coordinates().longitude()).isCloseTo(19.9355, within(1e-6));
        assertThat(wawel.cityName()).isEqualTo("Kraków");
        assertThat(wawel.countryCode()).isEqualTo("PL");
        assertThat(wawel.openingHoursRaw()).isEqualTo("Mo-Su 09:00-17:00");
        assertThat(wawel.tags())
                .containsEntry(GeoapifyCategoryMapper.CATEGORIES_TAG, "tourism.attraction")
                .containsEntry("opening_hours", "Mo-Su 09:00-17:00");
        assertThat(candidates.get(1).tags())
                .containsEntry(GeoapifyCategoryMapper.CATEGORIES_TAG, "tourism.sights.castle")
                .containsEntry("geoapify:datasource.sourcename", "openstreetmap")
                .containsEntry("geoapify:datasource.license", "ODbL");
        assertThat(client.search("   ", new GeoPoint(50.0540, 19.9354), 600.0)).isEmpty();
    }

    @Test
    void reportsRateLimitedOnHttp429() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GeoapifyPoiClient client =
                new GeoapifyPoiClient(builder, propertiesWithGeoapify("test-key"), unrestricted());
        server.expect(requestTo(EXPECTED_QUERY))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() ->
                        client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isInstanceOfSatisfying(
                        RateLimitedException.class,
                        ex -> assertThat(ex.provider()).isEqualTo(EnrichmentProvider.GEOAPIFY));
        server.verify();
    }

    @Test
    void refusesToSpendMoreThanOneRequestPerInterval() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GeoapifyCreditBudget budget =
                new GeoapifyCreditBudget(Clock.systemUTC(), Duration.ofMinutes(10), 150);
        GeoapifyPoiClient client =
                new GeoapifyPoiClient(builder, propertiesWithGeoapify("test-key"), budget);
        server.expect(requestTo(EXPECTED_QUERY))
                .andRespond(withSuccess(geoapifyResponse(List.of()), MediaType.APPLICATION_JSON));

        assertThat(client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isEmpty();
        server.verify();
        assertThatThrownBy(() ->
                        client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isInstanceOfSatisfying(
                        RateLimitedException.class,
                        ex -> assertThat(ex.provider()).isEqualTo(EnrichmentProvider.GEOAPIFY));
    }

    @Test
    void propagatesBadKeyAndServerFailuresForTheCompositeToClassify() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GeoapifyPoiClient client =
                new GeoapifyPoiClient(builder, propertiesWithGeoapify("test-key"), unrestricted());
        server.expect(requestTo(EXPECTED_QUERY)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        server.expect(requestTo(EXPECTED_QUERY)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() ->
                        client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isInstanceOf(HttpClientErrorException.Unauthorized.class);
        assertThatThrownBy(() ->
                        client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isInstanceOf(HttpClientErrorException.Forbidden.class);
        server.verify();
        server.reset();

        server.expect(requestTo(EXPECTED_QUERY)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThatThrownBy(() ->
                        client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isInstanceOf(HttpServerErrorException.class);
        server.verify();
    }

    @Test
    void rejectsMalformedAndBlankBodiesInsteadOfReportingNoMatch() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GeoapifyPoiClient client =
                new GeoapifyPoiClient(builder, propertiesWithGeoapify("test-key"), unrestricted());
        server.expect(requestTo(EXPECTED_QUERY))
                .andRespond(withSuccess("{bad", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() ->
                        client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isInstanceOf(OpenDataResponseException.class);
        server.verify();
        server.reset();

        server.expect(requestTo(EXPECTED_QUERY))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() ->
                        client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isInstanceOf(OpenDataResponseException.class);
        server.verify();
    }

    @Test
    void refundsTheDailyCreditWhenTheRequestFailsBeforeAResponse() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GeoapifyCreditBudget budget = new GeoapifyCreditBudget(Clock.systemUTC(), Duration.ZERO, 2);
        GeoapifyPoiClient client =
                new GeoapifyPoiClient(builder, propertiesWithGeoapify("test-key"), budget);
        server.expect(requestTo(EXPECTED_QUERY)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        server.expect(requestTo(EXPECTED_QUERY))
                .andRespond(withSuccess(geoapifyResponse(List.of()), MediaType.APPLICATION_JSON));
        server.expect(requestTo(EXPECTED_QUERY))
                .andRespond(withSuccess(geoapifyResponse(List.of()), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() ->
                        client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isInstanceOf(HttpClientErrorException.Unauthorized.class);
        assertThat(client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isEmpty();
        assertThat(client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isEmpty();
        server.verify();
        assertThatThrownBy(() ->
                        client.search("Wawel Royal Castle", new GeoPoint(50.0540, 19.9354), 600.0))
                .isInstanceOf(RateLimitedException.class);
    }

    @Test
    void treatsBlankAndMalformedResponsesAsProviderUnavailable() {
        assertThatThrownBy(() -> GeoapifyPoiClient.parseResponse(OpenDataHttp.readTree("")))
                .isInstanceOf(OpenDataHttp.MalformedResponseException.class);
        assertThatThrownBy(() ->
                        GeoapifyPoiClient.parseResponse(
                                OpenDataHttp.readTree("{\"type\":\"FeatureCollection\"}")))
                .isInstanceOf(OpenDataHttp.MalformedResponseException.class);
        assertThatThrownBy(() -> OpenDataHttp.readTree("{not-json"))
                .isInstanceOf(OpenDataHttp.MalformedResponseException.class);
        assertThat(
                        OpenDataHttp.isProviderUnavailable(
                                new OpenDataHttp.MalformedResponseException("blank")))
                .isTrue();
    }

    private static GeoapifyCreditBudget unrestricted() {
        return new GeoapifyCreditBudget(Clock.systemUTC(), Duration.ZERO, 150);
    }
}
