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
    void bindsDefaultThreeMirrorsAndOverpassIntervalWhenUrlOverrideIsBlank() {
        runner.run(context -> {
            EnrichmentProperties props = context.getBean(EnrichmentProperties.class);
            assertThat(props.overpassMinIntervalMs()).isEqualTo(2500L);
            assertThat(props.photonMinIntervalMs()).isEqualTo(1100L);
            assertThat(props.resolvedOverpassEndpoints())
                    .containsExactly(
                            "https://overpass-api.de/api/interpreter",
                            "https://overpass.private.coffee/api/interpreter",
                            "https://overpass.kumi.systems/api/interpreter");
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

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(EnrichmentProperties.class)
    static class PropertiesConfig {}
}
