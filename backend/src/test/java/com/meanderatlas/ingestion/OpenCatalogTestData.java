package com.meanderatlas.ingestion;

import com.meanderatlas.ingestion.application.EnrichmentProperties;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.AnchoredEnrichmentTarget;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

public final class OpenCatalogTestData {

    public static final String USER_AGENT = "MeanderAtlas/0.1-test";
    public static final String OVERPASS_URL = "https://overpass.example/api/interpreter";
    public static final String PHOTON_URL = "https://photon.example/api";
    public static final String GEOAPIFY_URL = "https://geoapify.example/v2/places";
    public static final String COMMONS_URL = "https://commons.example/w/api.php";
    public static final String WAWEL_THUMB_URL =
            "https://upload.wikimedia.org/wikipedia/commons/thumb/w/Wawel.jpg";
    public static final String BARBAKAN_THUMB_URL =
            "https://upload.wikimedia.org/wikipedia/commons/thumb/b/Barbakan.jpg";
    public static final String NO_FEATURES = "{\"features\":[]}";
    public static final String EMPTY_GEOSEARCH = "{\"query\":{\"geosearch\":[]}}";

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private OpenCatalogTestData() {}

    public static EnrichmentProperties properties() {
        return properties(true, 25, 2);
    }

    public static EnrichmentProperties properties(boolean enabled, int batchSize, int maxRetries) {
        return properties(enabled, batchSize, maxRetries, "");
    }

    public static EnrichmentProperties propertiesWithGeoapify(String geoapifyApiKey) {
        return properties(true, 25, 2, geoapifyApiKey);
    }

    public static EnrichmentProperties propertiesWithOverpass(
            String overpassUrl,
            String overpassMirrors,
            long overpassMinIntervalMs,
            long photonMinIntervalMs) {
        return propertiesWithOverpass(
                overpassUrl, overpassMirrors, overpassMinIntervalMs, photonMinIntervalMs, 0);
    }

    public static EnrichmentProperties propertiesWithOverpass(
            String overpassUrl,
            String overpassMirrors,
            long overpassMinIntervalMs,
            long photonMinIntervalMs,
            long geoapifyMinIntervalMs) {
        return new EnrichmentProperties(
                true,
                25,
                2,
                1000,
                5000,
                overpassUrl,
                overpassMirrors,
                PHOTON_URL,
                COMMONS_URL,
                "https://{lang}.wikipedia.example/api/rest_v1",
                "https://wikidata.example/w/api.php",
                USER_AGENT,
                overpassMinIntervalMs,
                photonMinIntervalMs,
                GEOAPIFY_URL,
                "",
                150,
                geoapifyMinIntervalMs,
                false,
                30,
                10,
                300,
                true);
    }

    private static EnrichmentProperties properties(
            boolean enabled, int batchSize, int maxRetries, String geoapifyApiKey) {
        return new EnrichmentProperties(
                enabled,
                batchSize,
                maxRetries,
                1000,
                5000,
                OVERPASS_URL,
                EnrichmentProperties.DEFAULT_OVERPASS_MIRRORS,
                PHOTON_URL,
                COMMONS_URL,
                "https://{lang}.wikipedia.example/api/rest_v1",
                "https://wikidata.example/w/api.php",
                USER_AGENT,
                0,
                0,
                GEOAPIFY_URL,
                geoapifyApiKey,
                150,
                0,
                false,
                30,
                10,
                300,
                true);
    }

    public static AnchoredEnrichmentTarget anchoredTarget(
            String name,
            double lat,
            double lng,
            CoordSource coordSource,
            @Nullable String countryCode) {
        return anchoredTarget(
                name, lat, lng, coordSource, PlaceCategory.UNCATEGORIZED, countryCode);
    }

    public static AnchoredEnrichmentTarget anchoredTarget(
            String name,
            double lat,
            double lng,
            CoordSource coordSource,
            PlaceCategory category,
            @Nullable String countryCode) {
        return new AnchoredEnrichmentTarget(
                PlaceId.random(),
                name,
                new GeoPoint(lat, lng),
                coordSource,
                category,
                CategorySource.HEURISTIC,
                null,
                null,
                countryCode,
                null);
    }

    public static Map<String, Object> overpassWay(
            long id, double lat, double lon, Map<String, String> tags) {
        return Map.of(
                "type", "way", "id", id, "center", Map.of("lat", lat, "lon", lon), "tags", tags);
    }

    public static Map<String, Object> overpassNode(
            long id, double lat, double lon, Map<String, String> tags) {
        return Map.of("type", "node", "id", id, "lat", lat, "lon", lon, "tags", tags);
    }

    public static String overpassResponse(Object... elements) {
        return json(Map.of("elements", List.of(elements)));
    }

    public static Map<String, Object> photonPoi(
            String osmRef,
            String osmTag,
            String name,
            String city,
            String countryCode,
            double lat,
            double lon) {
        String[] ref = osmRef.split("/", 2);
        String[] tag = osmTag.split("=", 2);
        return photonFeature(
                lat,
                lon,
                Map.of(
                        "osm_type",
                        ref[0],
                        "osm_id",
                        Long.parseLong(ref[1]),
                        "osm_key",
                        tag[0],
                        "osm_value",
                        tag[1],
                        "name",
                        name,
                        "city",
                        city,
                        "countrycode",
                        countryCode));
    }

    public static Map<String, Object> photonFeature(
            double lat, double lon, Map<String, Object> properties) {
        return Map.of(
                "geometry", Map.of("coordinates", List.of(lon, lat)), "properties", properties);
    }

    public static String photonResponse(Object... features) {
        return json(Map.of("features", List.of(features)));
    }

    public static Map<String, Object> geoapifyPoi(
            String name,
            String city,
            String countryCode,
            double lat,
            double lon,
            List<String> categories) {
        return geoapifyProperties(name, city, countryCode, lat, lon, categories, null, null);
    }

    public static Map<String, Object> geoapifyPoiWithHours(
            String name,
            String city,
            String countryCode,
            double lat,
            double lon,
            List<String> categories,
            String openingHours) {
        return geoapifyProperties(
                name, city, countryCode, lat, lon, categories, openingHours, null);
    }

    public static Map<String, Object> geoapifyPoiWithDatasource(
            String name,
            String city,
            String countryCode,
            double lat,
            double lon,
            List<String> categories,
            Map<String, String> datasource) {
        return geoapifyProperties(name, city, countryCode, lat, lon, categories, null, datasource);
    }

    public static Map<String, Object> geoapifyFeature(Map<String, Object> properties) {
        return Map.of("properties", properties);
    }

    public static String geoapifyResponse(List<Map<String, Object>> features) {
        return json(Map.of("features", features));
    }

    private static Map<String, Object> geoapifyProperties(
            String name,
            String city,
            String countryCode,
            double lat,
            double lon,
            List<String> categories,
            @Nullable String openingHours,
            @Nullable Map<String, String> datasource) {
        Stream<Stream<Map<String, Object>>> parts =
                Stream.of(
                        Stream.of(
                                Map.<String, Object>of(
                                        "name", name,
                                        "city", city,
                                        "country_code", countryCode,
                                        "lat", lat,
                                        "lon", lon,
                                        "categories", categories)),
                        Optional.ofNullable(openingHours)
                                .map(hours -> Map.<String, Object>of("opening_hours", hours))
                                .stream(),
                        Optional.ofNullable(datasource)
                                .map(source -> Map.<String, Object>of("datasource", source))
                                .stream());
        return parts.flatMap(part -> part)
                .flatMap(map -> map.entrySet().stream())
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public static String commonsThumbResponse(String thumbUrl) {
        return json(
                Map.of(
                        "query",
                        Map.of(
                                "pages",
                                List.of(
                                        Map.of(
                                                "imageinfo",
                                                List.of(Map.of("thumburl", thumbUrl)))))));
    }

    public static Map<String, Object> geosearchHit(long pageId, String title, double dist) {
        return Map.of("pageid", pageId, "title", title, "dist", dist);
    }

    public static String geosearchResponse(Object... hits) {
        return json(Map.of("query", Map.of("geosearch", List.of(hits))));
    }

    public static String pageImagesResponse(long pageId, String thumbUrl) {
        return json(
                Map.of(
                        "query",
                        Map.of(
                                "pages",
                                List.of(
                                        Map.of(
                                                "pageid",
                                                pageId,
                                                "thumbnail",
                                                Map.of("source", thumbUrl))))));
    }

    public static String json(Object value) {
        return JSON_MAPPER.writeValueAsString(value);
    }
}
