package com.meanderatlas.ingestion.adapter.http;

import static com.meanderatlas.ingestion.OpenCatalogTestData.GEOAPIFY_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.NO_FEATURES;
import static com.meanderatlas.ingestion.OpenCatalogTestData.OVERPASS_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.anchoredTarget;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyFeature;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyPoiWithHours;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geoapifyResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.photonPoi;
import static com.meanderatlas.ingestion.OpenCatalogTestData.photonResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.propertiesWithGeoapify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentLookupOutcome;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentProvider;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.PlaceCategory;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

class CompositeOpenPoiGeoapifyFallbackTest extends CompositeOpenPoiCatalogTestSupport {

    private static final String GEOAPIFY_WAWEL_QUERY_EXACT =
            GEOAPIFY_URL
                    + "?name=Wawel%20Royal%20Castle"
                    + "&filter=circle:19.935400,50.054000,600"
                    + "&bias=proximity:19.935400,50.054000&limit=5";
    private static final String GEOAPIFY_WAWEL_QUERY_APPROX =
            GEOAPIFY_URL
                    + "?name=Wawel%20Royal%20Castle"
                    + "&filter=circle:19.935400,50.054000,2500"
                    + "&bias=proximity:19.935400,50.054000&limit=5";

    @Test
    void fallsBackToGeoapifyWhenOverpassFailsAndGeoapifyHasThePlace() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget(
                        "Wawel Royal Castle",
                        50.0540,
                        19.9354,
                        CoordSource.TAKEOUT_S2_APPROX,
                        "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        geoapifyServer
                .expect(requestTo(GEOAPIFY_WAWEL_QUERY_APPROX))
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
                                                                "Mo-Su 09:00-17:00")))),
                                MediaType.APPLICATION_JSON));
        CompositeOpenPoiCatalogAdapter geoapifyAdapter =
                adapter(
                        propertiesWithGeoapify("test-key"),
                        new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO));

        Map<?, EnrichmentLookupOutcome> outcomes =
                geoapifyAdapter.enrichAnchoredBatch(List.of(wawel));

        verifyAll();
        assertThat(outcomes.get(wawel.placeId()))
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched -> {
                            assertThat(matched.match().category())
                                    .isEqualTo(PlaceCategory.LANDMARK);
                            assertThat(matched.match().subcategory())
                                    .isEqualTo("tourism.attraction");
                            assertThat(matched.match().cityName()).isEqualTo("Kraków");
                            assertThat(matched.match().openingHoursRaw())
                                    .isEqualTo("Mo-Su 09:00-17:00");
                        });
    }

    @Test
    void defersInsteadOfFailingWhenGeoapifyIsRateLimited() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel Royal Castle", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        geoapifyServer
                .expect(requestTo(GEOAPIFY_WAWEL_QUERY_EXACT))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel%20Royal%20Castle&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withSuccess(NO_FEATURES, MediaType.APPLICATION_JSON));
        CompositeOpenPoiCatalogAdapter geoapifyAdapter =
                adapter(
                        propertiesWithGeoapify("test-key"),
                        new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO));

        EnrichmentLookupOutcome outcome =
                geoapifyAdapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());

        verifyAll();
        assertThat(outcome)
                .isEqualTo(new EnrichmentLookupOutcome.RateLimited(EnrichmentProvider.GEOAPIFY));
    }

    @Test
    void fallsBackToPhotonWhenGeoapifyReturnsNoMatchDuringAnOverpassOutage() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel Royal Castle", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        geoapifyServer
                .expect(requestTo(GEOAPIFY_WAWEL_QUERY_EXACT))
                .andRespond(withSuccess(geoapifyResponse(List.of()), MediaType.APPLICATION_JSON));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel%20Royal%20Castle&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(
                        withSuccess(
                                photonResponse(
                                        photonPoi(
                                                "W/88",
                                                "historic=castle",
                                                "Wawel Royal Castle",
                                                "Krakow",
                                                "pl",
                                                50.0541,
                                                19.9355)),
                                MediaType.APPLICATION_JSON));
        CompositeOpenPoiCatalogAdapter geoapifyAdapter =
                adapter(
                        propertiesWithGeoapify("test-key"),
                        new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO));

        EnrichmentLookupOutcome outcome =
                geoapifyAdapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());

        verifyAll();
        assertThat(outcome)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched ->
                                assertThat(matched.match().category())
                                        .isEqualTo(PlaceCategory.LANDMARK));
    }

    @Test
    void defersWhenGeoapifyRejectsTheKeyOrIsUnavailableDuringAnOverpassOutage() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel Royal Castle", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        geoapifyServer
                .expect(requestTo(GEOAPIFY_WAWEL_QUERY_EXACT))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel%20Royal%20Castle&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withSuccess(NO_FEATURES, MediaType.APPLICATION_JSON));
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        geoapifyServer
                .expect(requestTo(GEOAPIFY_WAWEL_QUERY_EXACT))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel%20Royal%20Castle&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withSuccess(NO_FEATURES, MediaType.APPLICATION_JSON));
        CompositeOpenPoiCatalogAdapter geoapifyAdapter =
                adapter(
                        propertiesWithGeoapify("test-key"),
                        new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO));

        EnrichmentLookupOutcome rejectedKey =
                geoapifyAdapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());
        EnrichmentLookupOutcome unavailable =
                geoapifyAdapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());

        verifyAll();
        assertThat(rejectedKey)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Unavailable.class,
                        unavailableOutcome -> {
                            assertThat(unavailableOutcome.provider())
                                    .isEqualTo(EnrichmentProvider.OVERPASS);
                            assertThat(unavailableOutcome.retryAfter())
                                    .isEqualTo(FIXED_NOW.plusSeconds(1800));
                        });
        assertThat(unavailable)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Unavailable.class,
                        unavailableOutcome ->
                                assertThat(unavailableOutcome.retryAfter())
                                        .isEqualTo(FIXED_NOW.plusSeconds(1800)));
    }

    @Test
    void skipsGeoapifyForGenericPlaceholdersWithoutSpendingACredit() {
        PlaceEnrichmentTargetView droppedPin =
                anchoredTarget("Dropped Pin", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        EnrichmentLookupOutcome outcome =
                adapter(
                                propertiesWithGeoapify("test-key"),
                                new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO))
                        .enrichAnchoredBatch(List.of(droppedPin))
                        .get(droppedPin.placeId());

        verifyAll();
        assertThat(outcome)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Unavailable.class,
                        unavailable ->
                                assertThat(unavailable.provider())
                                        .isEqualTo(EnrichmentProvider.OVERPASS));
    }

    @Test
    void defersWithCooldownWhenFallbackProvidersReturnMalformedResponses() {
        PlaceEnrichmentTargetView wawel =
                anchoredTarget("Wawel Royal Castle", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        geoapifyServer
                .expect(requestTo(GEOAPIFY_WAWEL_QUERY_EXACT))
                .andRespond(withSuccess("{not-json", MediaType.APPLICATION_JSON));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Wawel%20Royal%20Castle&lat=50.054000&lon=19.935400&limit=5"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        CompositeOpenPoiCatalogAdapter geoapifyAdapter =
                adapter(
                        propertiesWithGeoapify("test-key"),
                        new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO));

        EnrichmentLookupOutcome outcome =
                geoapifyAdapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());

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
}
