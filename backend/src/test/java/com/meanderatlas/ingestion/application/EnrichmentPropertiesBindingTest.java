package com.meanderatlas.ingestion.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class EnrichmentPropertiesBindingTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(PropertiesConfig.class);

    @Test
    void bindsDefaultMirrorsAndEnrichmentPacingWhenUrlOverrideIsBlank() {
        runner.run(context -> {
            EnrichmentProperties props = context.getBean(EnrichmentProperties.class);
            assertThat(props.overpassMinIntervalMs()).isEqualTo(2500L);
            assertThat(props.photonMinIntervalMs()).isEqualTo(1100L);
            assertThat(props.overpassMaxClausesPerRequest()).isEqualTo(10);
            assertThat(props.providerCooldownSeconds()).isEqualTo(300L);
            assertThat(props.autoDrain()).isTrue();
            assertThat(props.resolvedOverpassEndpoints())
                    .containsExactly(
                            "https://overpass-api.de/api/interpreter",
                            "https://maps.mail.ru/osm/tools/overpass/api/interpreter");
        });
    }

    @Test
    void treatsWhitespaceOverpassUrlAsUnsetAndExplicitOverpassUrlAsSingleOverride() {
        runner.withPropertyValues(
                        "app.enrichment.overpass-url=   ",
                        "app.enrichment.overpass-mirrors=https://m1.example/api,https://m2.example/api")
                .run(context -> {
                    EnrichmentProperties props = context.getBean(EnrichmentProperties.class);
                    assertThat(props.resolvedOverpassEndpoints())
                            .containsExactly("https://m1.example/api", "https://m2.example/api");
                });

        runner.withPropertyValues(
                        "app.enrichment.overpass-url=https://override.example/api",
                        "app.enrichment.overpass-mirrors=https://m1.example/api,https://m2.example/api")
                .run(context -> {
                    EnrichmentProperties props = context.getBean(EnrichmentProperties.class);
                    assertThat(props.resolvedOverpassEndpoints())
                            .containsExactly("https://override.example/api");
                });
    }

    @Test
    void bindsGeoapifyFallbackDefaultsAndExplicitOverrides() {
        runner.run(context -> {
            EnrichmentProperties props = context.getBean(EnrichmentProperties.class);
            assertThat(props.geoapifyUrl()).isEqualTo("https://api.geoapify.com/v2/places");
            assertThat(props.geoapifyApiKey()).isEmpty();
            assertThat(props.geoapifyDailyRequestLimit()).isEqualTo(150);
            assertThat(props.geoapifyMinIntervalMs()).isEqualTo(1100L);
            assertThat(props.geoapifyDetailsEnabled()).isFalse();
        });

        runner.withPropertyValues(
                        "app.enrichment.geoapify-url=https://geoapify.example/v2/places",
                        "app.enrichment.geoapify-api-key=test-key",
                        "app.enrichment.geoapify-daily-request-limit=42",
                        "app.enrichment.geoapify-min-interval-ms=900",
                        "app.enrichment.geoapify-details-enabled=true")
                .run(context -> {
                    EnrichmentProperties props = context.getBean(EnrichmentProperties.class);
                    assertThat(props.geoapifyUrl()).isEqualTo("https://geoapify.example/v2/places");
                    assertThat(props.geoapifyApiKey()).isEqualTo("test-key");
                    assertThat(props.geoapifyDailyRequestLimit()).isEqualTo(42);
                    assertThat(props.geoapifyMinIntervalMs()).isEqualTo(900L);
                    assertThat(props.geoapifyDetailsEnabled()).isTrue();
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(EnrichmentProperties.class)
    static class PropertiesConfig {}
}
