package com.meanderatlas.ingestion.adapter.http;

import static com.meanderatlas.ingestion.OpenCatalogTestData.anchoredTarget;
import static com.meanderatlas.ingestion.OpenCatalogTestData.photonPoi;
import static com.meanderatlas.ingestion.OpenCatalogTestData.photonResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentLookupOutcome;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.UnanchoredLookupTarget;
import com.meanderatlas.shared.CoordSource;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class CompositeOpenPoiReverseAndUnanchoredTest extends CompositeOpenPoiCatalogTestSupport {

    @Test
    void reverseGeocodesCoordinateOnlyNamesAndResolvesUnanchoredTitlesViaPhotonWithoutGeosearch() {
        PlaceEnrichmentTargetView coordOnly =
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
}
