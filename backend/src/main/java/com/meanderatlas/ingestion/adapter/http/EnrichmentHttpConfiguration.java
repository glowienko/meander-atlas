package com.meanderatlas.ingestion.adapter.http;

import com.meanderatlas.ingestion.application.EnrichmentProperties;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EnrichmentProperties.class)
class EnrichmentHttpConfiguration {

    @Bean
    OverpassPoiClient overpassPoiClient(
            EnrichmentProperties properties, OverpassRequestBudget budget) {
        return new OverpassPoiClient(buildRestClientBuilder(properties), properties, budget);
    }

    @Bean
    OverpassRequestBudget overpassRequestBudget(EnrichmentProperties properties, Clock clock) {
        return new OverpassRequestBudget(
                clock, Duration.ofMillis(properties.overpassMinIntervalMs()));
    }

    @Bean
    PhotonPoiClient photonPoiClient(EnrichmentProperties properties, PhotonRequestBudget budget) {
        return new PhotonPoiClient(buildRestClientBuilder(properties), properties, budget);
    }

    @Bean
    PhotonRequestBudget photonRequestBudget(EnrichmentProperties properties, Clock clock) {
        return new PhotonRequestBudget(clock, Duration.ofMillis(properties.photonMinIntervalMs()));
    }

    @Bean
    GeoapifyPoiClient geoapifyPoiClient(
            EnrichmentProperties properties, GeoapifyCreditBudget budget) {
        return new GeoapifyPoiClient(buildRestClientBuilder(properties), properties, budget);
    }

    @Bean
    GeoapifyCreditBudget geoapifyCreditBudget(EnrichmentProperties properties, Clock clock) {
        return new GeoapifyCreditBudget(
                clock,
                Duration.ofMillis(properties.geoapifyMinIntervalMs()),
                properties.geoapifyDailyRequestLimit());
    }

    @Bean
    WikimediaPhotoClient wikimediaPhotoClient(EnrichmentProperties properties) {
        return new WikimediaPhotoClient(buildRestClientBuilder(properties), properties);
    }

    private static RestClient.Builder buildRestClientBuilder(EnrichmentProperties properties) {
        HttpClient httpClient =
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofMillis(properties.connectTimeoutMs()))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(properties.readTimeoutMs()));
        return RestClient.builder().requestFactory(requestFactory);
    }
}
