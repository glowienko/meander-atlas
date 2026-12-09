package com.meanderatlas.ingestion.adapter.http;

import static com.meanderatlas.ingestion.OpenCatalogTestData.NO_FEATURES;
import static com.meanderatlas.ingestion.OpenCatalogTestData.OVERPASS_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.anchoredTarget;
import static com.meanderatlas.ingestion.OpenCatalogTestData.photonPoi;
import static com.meanderatlas.ingestion.OpenCatalogTestData.photonResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.properties;
import static com.meanderatlas.ingestion.OpenCatalogTestData.propertiesWithGeoapify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.ingestion.application.EnrichmentProperties;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentLookupOutcome;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentProvider;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

class CompositeOpenPoiProviderFailoverTest extends CompositeOpenPoiCatalogTestSupport {

    @Test
    void reportsRateLimitedOnBudgetExhaustionAndHttp429() {
        CompositeOpenPoiCatalogAdapter pacedAdapter =
                adapter(
                        properties(),
                        new RequestIntervalBudget(Clock.systemUTC(), Duration.ofMinutes(5)));
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel Castle", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        PlaceEnrichmentTargetView eiffel =
                anchoredTarget("Eiffel Tower", 48.8584, 2.2945, CoordSource.TAKEOUT, "FR");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        Map<?, EnrichmentLookupOutcome> outcomes =
                pacedAdapter.enrichAnchoredBatch(List.of(wawel, eiffel));

        verifyAll();
        assertThat(outcomes.get(eiffel.placeId()))
                .isEqualTo(new EnrichmentLookupOutcome.RateLimited(EnrichmentProvider.OVERPASS));
        assertThat(outcomes.get(wawel.placeId()))
                .isEqualTo(new EnrichmentLookupOutcome.RateLimited(EnrichmentProvider.OVERPASS));
    }

    @Test
    void fallsBackToPhotonWhenEveryOverpassMirrorFails() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel Castle", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel%20Castle&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(
                        withSuccess(
                                photonResponse(
                                        photonPoi(
                                                "W/77",
                                                "historic=castle",
                                                "Wawel Castle",
                                                "Krakow",
                                                "pl",
                                                50.0541,
                                                19.9355)),
                                MediaType.APPLICATION_JSON));

        Map<?, EnrichmentLookupOutcome> outcomes = adapter.enrichAnchoredBatch(List.of(wawel));

        verifyAll();
        assertThat(outcomes.get(wawel.placeId()))
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched -> {
                            assertThat(matched.match().category())
                                    .isEqualTo(PlaceCategory.LANDMARK);
                            assertThat(matched.match().candidate().osmId()).isEqualTo("way/77");
                        });
    }

    @Test
    void defersTheBatchWhenOverpassAndPhotonAreUnavailable() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        PlaceEnrichmentTargetView eiffel =
                anchoredTarget("Eiffel Tower", 48.8584, 2.2945, CoordSource.TAKEOUT, "FR");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Eiffel%20Tower&lat=48.858400&lon=2.294500&limit=5"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        Map<?, EnrichmentLookupOutcome> outcomes =
                adapter.enrichAnchoredBatch(List.of(wawel, eiffel));

        verifyAll();
        assertThat(outcomes.get(wawel.placeId()))
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Unavailable.class,
                        unavailable -> {
                            assertThat(unavailable.provider()).isEqualTo(EnrichmentProvider.PHOTON);
                            assertThat(unavailable.retryAfter())
                                    .isEqualTo(FIXED_NOW.plusSeconds(300));
                        });
        assertThat(outcomes.get(eiffel.placeId()))
                .isInstanceOf(EnrichmentLookupOutcome.Unavailable.class);
    }

    @Test
    void failsTheBatchWhenOverpassRejectsTheQueryRatherThanDeferring() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(
                        withSuccess(
                                "{\"elements\":[],\"remark\":\"runtime error: Query timed out\"}",
                                MediaType.APPLICATION_JSON));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withSuccess(NO_FEATURES, MediaType.APPLICATION_JSON));

        EnrichmentLookupOutcome outcome =
                adapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());

        verifyAll();
        assertThat(outcome)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.TransientFailure.class,
                        failure -> assertThat(failure.error()).contains("remark"));
    }

    @Test
    void defersWhenEveryMirrorReturnsHtmlInsteadOfJson() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(
                        withSuccess(
                                "<html><body>OSM3S Response</body></html>", MediaType.TEXT_HTML));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withSuccess(NO_FEATURES, MediaType.APPLICATION_JSON));

        EnrichmentLookupOutcome outcome =
                adapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());

        verifyAll();
        assertThat(outcome)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Unavailable.class,
                        unavailable -> {
                            assertThat(unavailable.provider())
                                    .isEqualTo(EnrichmentProvider.OVERPASS);
                            assertThat(unavailable.retryAfter())
                                    .isEqualTo(FIXED_NOW.plusSeconds(1800));
                        });
    }

    @Test
    void defersWhenEveryMirrorReturnsABlankBodyOrNotFound() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withSuccess(NO_FEATURES, MediaType.APPLICATION_JSON));
        EnrichmentLookupOutcome blank =
                adapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());
        verifyAll();
        assertThat(blank).isInstanceOf(EnrichmentLookupOutcome.Unavailable.class);

        overpassServer.reset();
        photonServer.reset();
        overpassServer.expect(requestTo(OVERPASS_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withSuccess(NO_FEATURES, MediaType.APPLICATION_JSON));
        EnrichmentLookupOutcome notFound =
                adapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());
        verifyAll();
        assertThat(notFound).isInstanceOf(EnrichmentLookupOutcome.Unavailable.class);
    }

    @Test
    void defersWhenPhotonReturnsABlankBodyDuringAnOverpassOutage() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));

        EnrichmentLookupOutcome outcome =
                adapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());

        verifyAll();
        assertThat(outcome)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Unavailable.class,
                        unavailable ->
                                assertThat(unavailable.provider())
                                        .isEqualTo(EnrichmentProvider.PHOTON));
    }

    @Test
    void defersWhenAMirrorRejectsTheRequestWithForbidden() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer.expect(requestTo(OVERPASS_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withSuccess(NO_FEATURES, MediaType.APPLICATION_JSON));

        EnrichmentLookupOutcome outcome =
                adapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());

        verifyAll();
        assertThat(outcome)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Unavailable.class,
                        unavailable ->
                                assertThat(unavailable.provider())
                                        .isEqualTo(EnrichmentProvider.OVERPASS));
    }

    @Test
    void defersWhenPhotonRejectsTheRequestWithForbidden() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        EnrichmentLookupOutcome outcome =
                adapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());

        verifyAll();
        assertThat(outcome)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Unavailable.class,
                        unavailable -> {
                            assertThat(unavailable.provider()).isEqualTo(EnrichmentProvider.PHOTON);
                            assertThat(unavailable.retryAfter())
                                    .isEqualTo(FIXED_NOW.plusSeconds(300));
                        });
    }

    @Test
    void shortCircuitsRemainingBatchTargetsToPhotonOutageCooldownInsteadOfRateLimitStorm() {
        PlaceEnrichmentTargetView first =
                anchoredTarget("Wawel Castle", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        PlaceEnrichmentTargetView second =
                anchoredTarget("Main Square", 50.0619, 19.9368, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel%20Castle&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        EnrichmentProperties props = propertiesWithGeoapify("");
        CompositeOpenPoiCatalogAdapter pacedAdapter =
                new CompositeOpenPoiCatalogAdapter(
                        new OverpassPoiClient(
                                overpassBuilder,
                                props,
                                new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO)),
                        new PhotonPoiClient(
                                photonBuilder,
                                props,
                                new RequestIntervalBudget(FIXED_CLOCK, Duration.ofSeconds(1))),
                        new GeoapifyPoiClient(
                                geoapifyBuilder,
                                props,
                                new GeoapifyCreditBudget(Clock.systemUTC(), Duration.ZERO, 150)),
                        new WikimediaPhotoClient(wikiBuilder, props),
                        props,
                        FIXED_CLOCK);

        Map<PlaceId, EnrichmentLookupOutcome> outcomes =
                pacedAdapter.enrichAnchoredBatch(List.of(first, second));

        verifyAll();
        for (PlaceEnrichmentTargetView target : List.of(first, second)) {
            assertThat(outcomes.get(target.placeId()))
                    .isInstanceOfSatisfying(
                            EnrichmentLookupOutcome.Unavailable.class,
                            unavailable -> {
                                assertThat(unavailable.provider())
                                        .isEqualTo(EnrichmentProvider.PHOTON);
                                assertThat(unavailable.retryAfter())
                                        .isEqualTo(FIXED_NOW.plusSeconds(300));
                            });
        }
    }
}
