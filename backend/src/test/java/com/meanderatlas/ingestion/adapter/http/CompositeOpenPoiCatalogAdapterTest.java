package com.meanderatlas.ingestion.adapter.http;

import static com.meanderatlas.ingestion.OpenCatalogTestData.BARBAKAN_THUMB_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.COMMONS_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.GEOAPIFY_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.NO_FEATURES;
import static com.meanderatlas.ingestion.OpenCatalogTestData.OVERPASS_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.WAWEL_THUMB_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.anchoredTarget;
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
import static com.meanderatlas.ingestion.OpenCatalogTestData.properties;
import static com.meanderatlas.ingestion.OpenCatalogTestData.propertiesWithGeoapify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.meanderatlas.ingestion.application.EnrichmentProperties;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.AnchoredEnrichmentTarget;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentLookupOutcome;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentProvider;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.UnanchoredLookupTarget;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CompositeOpenPoiCatalogAdapterTest {

    private static final String WAWEL_COMMONS_QUERY =
            COMMONS_URL
                    + "?action=query&titles=File:Wawel.jpg&prop=imageinfo&iiprop=url&iiurlwidth=640&format=json&formatversion=2";
    private static final String WAWEL_OVERPASS_RESPONSE =
            overpassResponse(
                    overpassWay(
                            77,
                            50.0541,
                            19.9355,
                            Map.of(
                                    "name", "Wawel Castle",
                                    "historic", "castle",
                                    "wikimedia_commons", "File:Wawel.jpg")));
    private static final String BARBAKAN_OVERPASS_RESPONSE =
            overpassResponse(
                    overpassWay(
                            99,
                            50.0654,
                            19.9416,
                            Map.of(
                                    "name", "Barbakan",
                                    "name:en", "Kraków Barbican",
                                    "historic", "fort")));
    private static final String BARBAKAN_EXTERNAL_IMAGE_RESPONSE =
            overpassResponse(
                    overpassWay(
                            99,
                            50.0654,
                            19.9416,
                            Map.of(
                                    "name", "Barbakan",
                                    "name:en", "Kraków Barbican",
                                    "historic", "fort",
                                    "image", "https://external.example/barbakan.jpg")));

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

    private static final Instant FIXED_NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    private final RestClient.Builder overpassBuilder = RestClient.builder();
    private final RestClient.Builder photonBuilder = RestClient.builder();
    private final RestClient.Builder geoapifyBuilder = RestClient.builder();
    private final RestClient.Builder wikiBuilder = RestClient.builder();
    private final MockRestServiceServer overpassServer =
            MockRestServiceServer.bindTo(overpassBuilder).build();
    private final MockRestServiceServer photonServer =
            MockRestServiceServer.bindTo(photonBuilder).build();
    private final MockRestServiceServer geoapifyServer =
            MockRestServiceServer.bindTo(geoapifyBuilder).build();
    private final MockRestServiceServer wikiServer =
            MockRestServiceServer.bindTo(wikiBuilder).build();
    private final CompositeOpenPoiCatalogAdapter adapter =
            adapter(properties(), new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO));

    @Test
    void usesOverpassFirstAttachesPhotoAndFallsBackToPhotonWithoutGeosearchCalls() {
        AnchoredEnrichmentTarget wawel =
                anchoredTarget(
                        "Wawel Castle", 50.0540, 19.9354, CoordSource.TAKEOUT_S2_APPROX, "PL");
        AnchoredEnrichmentTarget cafe =
                anchoredTarget("Cafe Camelot", 50.0630, 19.9390, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withSuccess(WAWEL_OVERPASS_RESPONSE, MediaType.APPLICATION_JSON));
        wikiServer
                .expect(requestTo(WAWEL_COMMONS_QUERY))
                .andRespond(
                        withSuccess(
                                commonsThumbResponse(WAWEL_THUMB_URL), MediaType.APPLICATION_JSON));
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/api?q=Cafe%20Camelot&lat=50.063000&lon=19.939000&limit=5"))
                .andRespond(
                        withSuccess(
                                photonResponse(
                                        photonPoi(
                                                "N/88",
                                                "amenity=cafe",
                                                "Cafe Camelot",
                                                "Krakow",
                                                "pl",
                                                50.0631,
                                                19.9391)),
                                MediaType.APPLICATION_JSON));

        Map<?, EnrichmentLookupOutcome> outcomes =
                adapter.enrichAnchoredBatch(List.of(wawel, cafe));

        verifyAll();
        assertThat(outcomes.get(wawel.placeId()))
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched -> {
                            assertThat(matched.match().category())
                                    .isEqualTo(PlaceCategory.LANDMARK);
                            assertThat(matched.match().photoUrl()).isEqualTo(WAWEL_THUMB_URL);
                        });
        assertThat(outcomes.get(cafe.placeId()))
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched -> {
                            assertThat(matched.match().category())
                                    .isEqualTo(PlaceCategory.CAFE_BAR);
                            assertThat(matched.match().cityName()).isEqualTo("Krakow");
                            assertThat(matched.match().photoUrl()).isNull();
                        });
    }

    @Test
    void keepsMatchWithoutPhotoWhenWikimediaFails() {
        AnchoredEnrichmentTarget wawel =
                anchoredTarget("Wawel Castle", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withSuccess(WAWEL_OVERPASS_RESPONSE, MediaType.APPLICATION_JSON));
        wikiServer
                .expect(requestTo(WAWEL_COMMONS_QUERY))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        EnrichmentLookupOutcome outcome =
                adapter.enrichAnchoredBatch(List.of(wawel)).get(wawel.placeId());

        verifyAll();
        assertThat(outcome)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched -> assertThat(matched.match().photoUrl()).isNull());
    }

    @Test
    void resolvesPhotoViaGeosearchWhenOsmTagsYieldNoPhotoAndToleratesGeosearchErrors() {
        AnchoredEnrichmentTarget barbakan =
                anchoredTarget("Kraków Barbican", 50.0654, 19.9416, CoordSource.TAKEOUT, "PL");
        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withSuccess(BARBAKAN_OVERPASS_RESPONSE, MediaType.APPLICATION_JSON));
        wikiServer
                .expect(
                        requestTo(
                                "https://en.wikipedia.example/w/api.php?action=query&list=geosearch&gscoord=50.065400%7C19.941600&gsradius=250&gslimit=3&format=json"))
                .andRespond(
                        withSuccess(
                                geosearchResponse(geosearchHit(202, "Kraków Barbican", 12.0)),
                                MediaType.APPLICATION_JSON));
        wikiServer
                .expect(
                        requestTo(
                                "https://en.wikipedia.example/w/api.php?action=query&pageids=202&prop=pageimages&pithumbsize=800&format=json&formatversion=2"))
                .andRespond(
                        withSuccess(
                                pageImagesResponse(202, BARBAKAN_THUMB_URL),
                                MediaType.APPLICATION_JSON));

        EnrichmentLookupOutcome resolved =
                adapter.enrichAnchoredBatch(List.of(barbakan)).get(barbakan.placeId());
        verifyAll();
        overpassServer.reset();
        wikiServer.reset();
        assertThat(resolved)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched ->
                                assertThat(matched.match().photoUrl())
                                        .isEqualTo(BARBAKAN_THUMB_URL));

        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(
                        withSuccess(BARBAKAN_EXTERNAL_IMAGE_RESPONSE, MediaType.APPLICATION_JSON));
        wikiServer
                .expect(
                        requestTo(
                                "https://en.wikipedia.example/w/api.php?action=query&list=geosearch&gscoord=50.065400%7C19.941600&gsradius=250&gslimit=3&format=json"))
                .andRespond(
                        withSuccess(
                                geosearchResponse(geosearchHit(202, "Kraków Barbican", 12.0)),
                                MediaType.APPLICATION_JSON));
        wikiServer
                .expect(
                        requestTo(
                                "https://en.wikipedia.example/w/api.php?action=query&pageids=202&prop=pageimages&pithumbsize=800&format=json&formatversion=2"))
                .andRespond(
                        withSuccess(
                                pageImagesResponse(202, BARBAKAN_THUMB_URL),
                                MediaType.APPLICATION_JSON));

        EnrichmentLookupOutcome fallbackFromExternalImage =
                adapter.enrichAnchoredBatch(List.of(barbakan)).get(barbakan.placeId());
        verifyAll();
        overpassServer.reset();
        wikiServer.reset();
        assertThat(fallbackFromExternalImage)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched ->
                                assertThat(matched.match().photoUrl())
                                        .isEqualTo(BARBAKAN_THUMB_URL));

        overpassServer
                .expect(requestTo(OVERPASS_URL))
                .andRespond(withSuccess(BARBAKAN_OVERPASS_RESPONSE, MediaType.APPLICATION_JSON));
        wikiServer
                .expect(
                        requestTo(
                                "https://en.wikipedia.example/w/api.php?action=query&list=geosearch&gscoord=50.065400%7C19.941600&gsradius=250&gslimit=3&format=json"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        EnrichmentLookupOutcome nonFatal =
                adapter.enrichAnchoredBatch(List.of(barbakan)).get(barbakan.placeId());
        verifyAll();
        assertThat(nonFatal)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched -> assertThat(matched.match().photoUrl()).isNull());
    }

    @Test
    void reportsRateLimitedOnBudgetExhaustionAndHttp429() {
        CompositeOpenPoiCatalogAdapter pacedAdapter =
                adapter(
                        properties(),
                        new RequestIntervalBudget(Clock.systemUTC(), Duration.ofMinutes(5)));
        AnchoredEnrichmentTarget wawel =
                anchoredTarget("Wawel Castle", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        AnchoredEnrichmentTarget eiffel =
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
        AnchoredEnrichmentTarget wawel =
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
        AnchoredEnrichmentTarget wawel =
                anchoredTarget("Wawel", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        AnchoredEnrichmentTarget eiffel =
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
        AnchoredEnrichmentTarget wawel =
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
        AnchoredEnrichmentTarget wawel =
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
        AnchoredEnrichmentTarget wawel =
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
        AnchoredEnrichmentTarget wawel =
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
        AnchoredEnrichmentTarget wawel =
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
    void reverseGeocodesCoordinateOnlyNamesAndResolvesUnanchoredTitlesViaPhotonWithoutGeosearch() {
        AnchoredEnrichmentTarget coordOnly =
                anchoredTarget(
                        "52.226346,5.177603", 52.226346, 5.177603, CoordSource.TAKEOUT, "NL");
        photonServer
                .expect(
                        requestTo(
                                "https://photon.example/reverse?lat=52.226346&lon=5.177603&limit=3"))
                .andRespond(
                        withSuccess(
                                photonResponse(
                                        photonPoi(
                                                "W/7001",
                                                "historic=monument",
                                                "Marktplein Hilversum",
                                                "Hilversum",
                                                "nl",
                                                52.2263,
                                                5.1776)),
                                MediaType.APPLICATION_JSON));
        photonServer
                .expect(requestTo("https://photon.example/api?q=Colosseum&limit=5"))
                .andRespond(
                        withSuccess(
                                photonResponse(
                                        photonPoi(
                                                "W/555",
                                                "historic=monument",
                                                "Colosseum",
                                                "Rome",
                                                "it",
                                                41.8902,
                                                12.4922)),
                                MediaType.APPLICATION_JSON));

        EnrichmentLookupOutcome reversed =
                adapter.enrichAnchoredBatch(List.of(coordOnly)).get(coordOnly.placeId());
        EnrichmentLookupOutcome global =
                adapter.resolveUnanchored(
                        new UnanchoredLookupTarget(UUID.randomUUID(), "Colosseum", null, "IT"));

        verifyAll();
        assertThat(reversed)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched -> {
                            assertThat(matched.match().candidate().name())
                                    .isEqualTo("Marktplein Hilversum");
                            assertThat(matched.match().cityName()).isEqualTo("Hilversum");
                        });
        assertThat(global)
                .isInstanceOfSatisfying(
                        EnrichmentLookupOutcome.Matched.class,
                        matched -> assertThat(matched.match().cityName()).isEqualTo("Rome"));
    }

    @Test
    void fallsBackToGeoapifyWhenOverpassFailsAndGeoapifyHasThePlace() {
        AnchoredEnrichmentTarget wawel =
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
        AnchoredEnrichmentTarget wawel =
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
        AnchoredEnrichmentTarget wawel =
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
    void defersWhenPhotonRejectsTheRequestWithForbidden() {
        AnchoredEnrichmentTarget wawel =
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
    void defersWhenGeoapifyRejectsTheKeyOrIsUnavailableDuringAnOverpassOutage() {
        AnchoredEnrichmentTarget wawel =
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
        AnchoredEnrichmentTarget droppedPin =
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
    void shortCircuitsRemainingBatchTargetsToPhotonOutageCooldownInsteadOfRateLimitStorm() {
        AnchoredEnrichmentTarget first =
                anchoredTarget("Wawel Castle", 50.0540, 19.9354, CoordSource.TAKEOUT, "PL");
        AnchoredEnrichmentTarget second =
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
        for (AnchoredEnrichmentTarget target : List.of(first, second)) {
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

    @Test
    void defersWithCooldownWhenFallbackProvidersReturnMalformedResponses() {
        AnchoredEnrichmentTarget wawel =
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

    private CompositeOpenPoiCatalogAdapter adapter(
            EnrichmentProperties props, RequestIntervalBudget overpassBudget) {
        return new CompositeOpenPoiCatalogAdapter(
                new OverpassPoiClient(overpassBuilder, props, overpassBudget),
                new PhotonPoiClient(
                        photonBuilder,
                        props,
                        new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO)),
                new GeoapifyPoiClient(
                        geoapifyBuilder,
                        props,
                        new GeoapifyCreditBudget(Clock.systemUTC(), Duration.ZERO, 150)),
                new WikimediaPhotoClient(wikiBuilder, props),
                props,
                FIXED_CLOCK);
    }

    private void verifyAll() {
        overpassServer.verify();
        photonServer.verify();
        geoapifyServer.verify();
        wikiServer.verify();
    }
}
