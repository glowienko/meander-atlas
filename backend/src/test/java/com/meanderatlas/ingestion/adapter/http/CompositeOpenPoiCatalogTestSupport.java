package com.meanderatlas.ingestion.adapter.http;

import static com.meanderatlas.ingestion.OpenCatalogTestData.properties;
import static org.junit.jupiter.api.Assertions.assertAll;

import com.meanderatlas.ingestion.application.EnrichmentProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

abstract class CompositeOpenPoiCatalogTestSupport {

    protected static final Instant FIXED_NOW = Instant.parse("2026-01-01T00:00:00Z");
    protected static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    protected final RestClient.Builder overpassBuilder = RestClient.builder();
    protected final RestClient.Builder photonBuilder = RestClient.builder();
    protected final RestClient.Builder geoapifyBuilder = RestClient.builder();
    protected final RestClient.Builder wikiBuilder = RestClient.builder();
    protected final MockRestServiceServer overpassServer =
            MockRestServiceServer.bindTo(overpassBuilder).build();
    protected final MockRestServiceServer photonServer =
            MockRestServiceServer.bindTo(photonBuilder).build();
    protected final MockRestServiceServer geoapifyServer =
            MockRestServiceServer.bindTo(geoapifyBuilder).build();
    protected final MockRestServiceServer wikiServer =
            MockRestServiceServer.bindTo(wikiBuilder).build();
    protected final CompositeOpenPoiCatalogAdapter adapter =
            adapter(properties(), new RequestIntervalBudget(Clock.systemUTC(), Duration.ZERO));

    protected final CompositeOpenPoiCatalogAdapter adapter(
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

    protected void verifyAll() {
        assertAll(
                overpassServer::verify,
                photonServer::verify,
                geoapifyServer::verify,
                wikiServer::verify);
    }
}
