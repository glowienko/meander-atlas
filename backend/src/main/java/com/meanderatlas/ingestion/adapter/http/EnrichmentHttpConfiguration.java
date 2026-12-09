package com.meanderatlas.ingestion.adapter.http;

import com.meanderatlas.ingestion.application.EnrichmentProperties;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EnrichmentProperties.class)
class EnrichmentHttpConfiguration {

    static final String OVERPASS_REQUEST_BUDGET = "overpassRequestBudget";
    static final String PHOTON_REQUEST_BUDGET = "photonRequestBudget";

    @Bean
    JdkClientHttpRequestFactory enrichmentRequestFactory(EnrichmentProperties properties) {
        HttpClient httpClient =
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofMillis(properties.connectTimeoutMs()))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(properties.readTimeoutMs()));
        return requestFactory;
    }

    @Bean
    OverpassPoiClient overpassPoiClient(
            EnrichmentProperties properties,
            JdkClientHttpRequestFactory requestFactory,
            @Qualifier(OVERPASS_REQUEST_BUDGET) RequestIntervalBudget budget) {
        return new OverpassPoiClient(
                restClientBuilder(requestFactory, properties.overpassUrl()), properties, budget);
    }

    @Bean
    @Qualifier(OVERPASS_REQUEST_BUDGET)
    RequestIntervalBudget overpassRequestBudget(EnrichmentProperties properties, Clock clock) {
        return new RequestIntervalBudget(
                clock, Duration.ofMillis(properties.overpassMinIntervalMs()));
    }

    @Bean
    PhotonPoiClient photonPoiClient(
            EnrichmentProperties properties,
            JdkClientHttpRequestFactory requestFactory,
            @Qualifier(PHOTON_REQUEST_BUDGET) RequestIntervalBudget budget) {
        return new PhotonPoiClient(
                restClientBuilder(requestFactory, properties.photonUrl()), properties, budget);
    }

    @Bean
    @Qualifier(PHOTON_REQUEST_BUDGET)
    RequestIntervalBudget photonRequestBudget(EnrichmentProperties properties, Clock clock) {
        return new RequestIntervalBudget(
                clock, Duration.ofMillis(properties.photonMinIntervalMs()));
    }

    @Bean
    GeoapifyPoiClient geoapifyPoiClient(
            EnrichmentProperties properties,
            JdkClientHttpRequestFactory requestFactory,
            GeoapifyCreditBudget budget) {
        return new GeoapifyPoiClient(
                restClientBuilder(requestFactory, properties.geoapifyUrl()), properties, budget);
    }

    @Bean
    GeoapifyCreditBudget geoapifyCreditBudget(EnrichmentProperties properties, Clock clock) {
        return new GeoapifyCreditBudget(
                clock,
                Duration.ofMillis(properties.geoapifyMinIntervalMs()),
                properties.geoapifyDailyRequestLimit());
    }

    @Bean
    WikimediaPhotoClient wikimediaPhotoClient(
            EnrichmentProperties properties, JdkClientHttpRequestFactory requestFactory) {
        return new WikimediaPhotoClient(restClientBuilder(requestFactory), properties);
    }

    private static RestClient.Builder restClientBuilder(
            JdkClientHttpRequestFactory requestFactory) {
        return RestClient.builder().requestFactory(requestFactory);
    }

    private static RestClient.Builder restClientBuilder(
            JdkClientHttpRequestFactory requestFactory, String baseUrl) {
        RestClient.Builder builder = restClientBuilder(requestFactory);
        return baseUrl.isBlank() ? builder : builder.baseUrl(baseUrl);
    }
}
