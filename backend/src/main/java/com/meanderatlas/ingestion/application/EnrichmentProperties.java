package com.meanderatlas.ingestion.application;

import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app.enrichment")
public record EnrichmentProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("25") int batchSize,
        @DefaultValue("3") int maxRetries,
        @DefaultValue("5000") long connectTimeoutMs,
        @DefaultValue("30000") long readTimeoutMs,
        @DefaultValue("") String overpassUrl,
        @DefaultValue(DEFAULT_OVERPASS_MIRRORS) String overpassMirrors,
        @DefaultValue("https://photon.komoot.io/api") String photonUrl,
        @DefaultValue("https://commons.wikimedia.org/w/api.php") String wikimediaCommonsApiUrl,
        @DefaultValue("https://{lang}.wikipedia.org/api/rest_v1") String wikipediaRestUrlTemplate,
        @DefaultValue("https://www.wikidata.org/w/api.php") String wikidataApiUrl,
        @DefaultValue("MeanderAtlas/0.1 (local-personal-atlas)") String wikimediaUserAgent,
        @DefaultValue("2500") long overpassMinIntervalMs,
        @DefaultValue("1100") long photonMinIntervalMs,
        @DefaultValue("https://api.geoapify.com/v2/places") String geoapifyUrl,
        @DefaultValue("") String geoapifyApiKey,
        @DefaultValue("150") int geoapifyDailyRequestLimit,
        @DefaultValue("1100") long geoapifyMinIntervalMs,
        @DefaultValue("false") boolean geoapifyDetailsEnabled,
        @DefaultValue("30") long requeueCooldownMinutes,
        @DefaultValue("10") int overpassMaxClausesPerRequest,
        @DefaultValue("300") long providerCooldownSeconds,
        @DefaultValue("true") boolean autoDrain) {

    public static final String DEFAULT_OVERPASS_URL = "https://overpass-api.de/api/interpreter";
    public static final String DEFAULT_OVERPASS_MIRRORS =
            "https://overpass-api.de/api/interpreter,"
                    + "https://maps.mail.ru/osm/tools/overpass/api/interpreter";

    public List<String> resolvedOverpassEndpoints() {
        String override = overpassUrl.trim();
        if (!override.isEmpty()) {
            return List.of(override);
        }
        List<String> mirrors =
                Arrays.stream(overpassMirrors.split(","))
                        .map(String::trim)
                        .filter(url -> !url.isEmpty())
                        .distinct()
                        .toList();
        return mirrors.isEmpty() ? List.of(DEFAULT_OVERPASS_URL) : mirrors;
    }
}
