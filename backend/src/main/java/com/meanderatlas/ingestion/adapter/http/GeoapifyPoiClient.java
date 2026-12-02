package com.meanderatlas.ingestion.adapter.http;

import com.meanderatlas.ingestion.adapter.http.OpenDataHttp.OpenDataResponseException;
import com.meanderatlas.ingestion.application.EnrichmentProperties;
import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.ingestion.domain.enrichment.GeoapifyCategoryMapper;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentProvider;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.OpenPoiCandidate;
import com.meanderatlas.shared.GeoPoint;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

class GeoapifyPoiClient {

    private static final int SEARCH_LIMIT = 5;
    private static final String API_KEY_HEADER = "x-api-key";
    private static final String OPENING_HOURS_TAG = "opening_hours";
    private static final String DATASOURCE_TAG_PREFIX = "geoapify:datasource.";

    private final OpenDataHttp http;
    private final EnrichmentProperties properties;
    private final GeoapifyCreditBudget budget;

    GeoapifyPoiClient(
            RestClient.Builder builder,
            EnrichmentProperties properties,
            GeoapifyCreditBudget budget) {
        this.http = new OpenDataHttp(builder, properties.wikimediaUserAgent());
        this.properties = properties;
        this.budget = budget;
    }

    List<OpenPoiCandidate> search(String query, GeoPoint anchor, double radiusMeters) {
        String normalizedQuery = TextNormalizer.trimToNull(query);
        if (normalizedQuery == null) {
            return List.of();
        }
        String longitude = OpenDataHttp.formatCoordinate(anchor.longitude());
        String latitude = OpenDataHttp.formatCoordinate(anchor.latitude());
        URI uri =
                UriComponentsBuilder.fromUriString(properties.geoapifyUrl())
                        .queryParam("name", normalizedQuery)
                        .queryParam(
                                "filter",
                                "circle:"
                                        + longitude
                                        + ","
                                        + latitude
                                        + ","
                                        + formatRadius(radiusMeters))
                        .queryParam("bias", "proximity:" + longitude + "," + latitude)
                        .queryParam("limit", SEARCH_LIMIT)
                        .build()
                        .encode()
                        .toUri();
        return parseResponse(authorize(uri));
    }

    private JsonNode authorize(URI uri) {
        if (!budget.tryAcquire()) {
            throw new OpenDataHttp.RateLimitedException(
                    EnrichmentProvider.GEOAPIFY, budget.retryAfter());
        }
        try {
            return http.get(uri, Map.of(API_KEY_HEADER, properties.geoapifyApiKey()));
        } catch (RestClientException ex) {
            budget.refund();
            if (ex instanceof HttpClientErrorException clientError
                    && clientError.getStatusCode().value()
                            == HttpStatus.TOO_MANY_REQUESTS.value()) {
                throw new OpenDataHttp.RateLimitedException(
                        EnrichmentProvider.GEOAPIFY, budget.retryAfter());
            }
            throw ex;
        }
    }

    private static String formatRadius(double radiusMeters) {
        return String.format(Locale.ROOT, "%.0f", radiusMeters);
    }

    static List<OpenPoiCandidate> parseResponse(JsonNode root) {
        JsonNode features = root.path("features");
        if (!root.isObject() || !features.isArray()) {
            throw new OpenDataResponseException("Missing features array in Geoapify response");
        }
        return StreamSupport.stream(features.spliterator(), false)
                .map(GeoapifyPoiClient::parseFeature)
                .flatMap(Optional::stream)
                .toList();
    }

    private static Optional<OpenPoiCandidate> parseFeature(JsonNode feature) {
        JsonNode props = feature.path("properties");
        if (!props.isObject()) {
            return Optional.empty();
        }
        String name = textOrNull(props, "name");
        Optional<GeoPoint> coordinates =
                OpenDataHttp.validPoint(props.get("lat"), props.get("lon"));
        if (name == null || coordinates.isEmpty()) {
            return Optional.empty();
        }
        String openingHours = textOrNull(props, "opening_hours");
        String cityName = textOrNull(props, "city");
        String countryCode = uppercaseOrNull(textOrNull(props, "country_code"));
        return Optional.of(
                new OpenPoiCandidate(
                        null,
                        name,
                        coordinates.get(),
                        tagsOf(
                                textList(props.get("categories")),
                                openingHours,
                                props.path("datasource")),
                        cityName,
                        countryCode,
                        openingHours));
    }

    private static Map<String, String> tagsOf(
            List<String> categories, @Nullable String openingHours, JsonNode datasource) {
        Stream<Map.Entry<String, String>> categoryTags =
                categories.isEmpty()
                        ? Stream.empty()
                        : Stream.of(
                                Map.entry(
                                        GeoapifyCategoryMapper.CATEGORIES_TAG,
                                        String.join(",", categories)));
        Stream<Map.Entry<String, String>> hoursTags =
                Optional.ofNullable(openingHours)
                        .map(hours -> Map.entry(OPENING_HOURS_TAG, hours))
                        .stream();
        return Stream.concat(
                        Stream.concat(categoryTags, hoursTags),
                        datasourceTags(datasource).entrySet().stream())
                .collect(
                        Collectors.toUnmodifiableMap(
                                Map.Entry::getKey, Map.Entry::getValue, (a, _) -> a));
    }

    private static Map<String, String> datasourceTags(JsonNode datasource) {
        if (!datasource.isObject()) {
            return Map.of();
        }
        return datasource.properties().stream()
                .flatMap(entry ->
                        Optional.ofNullable(
                                TextNormalizer.trimToNull(entry.getValue().asString("")))
                                .map(value ->
                                        Map.entry(DATASOURCE_TAG_PREFIX + entry.getKey(), value))
                                .stream())
                .collect(
                        Collectors.toUnmodifiableMap(
                                Map.Entry::getKey, Map.Entry::getValue, (a, _) -> a));
    }

    private static List<String> textList(@Nullable JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        return StreamSupport.stream(node.spliterator(), false)
                .filter(JsonNode::isString)
                .map(element -> TextNormalizer.trimToNull(element.stringValue()))
                .filter(Objects::nonNull)
                .toList();
    }

    private static @Nullable String uppercaseOrNull(@Nullable String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }

    private static @Nullable String textOrNull(JsonNode node, String fieldName) {
        JsonNode field = node.get(fieldName);
        if (field == null || field.isNull() || !field.isString()) {
            return null;
        }
        return TextNormalizer.trimToNull(field.stringValue());
    }
}
