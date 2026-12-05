package com.meanderatlas.ingestion.adapter.http;

import com.meanderatlas.ingestion.adapter.http.OpenDataHttp.OpenDataResponseException;
import com.meanderatlas.ingestion.application.EnrichmentProperties;
import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.AnchoredEnrichmentTarget;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentProvider;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.OpenPoiCandidate;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiMatcher;
import com.meanderatlas.shared.GeoPoint;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

class OverpassPoiClient {

    private static final Logger LOG = LoggerFactory.getLogger(OverpassPoiClient.class);
    private static final int HTTP_TOO_MANY_REQUESTS = 429;
    private static final Set<Integer> FAILOVER_CLIENT_STATUSES = Set.of(404, 405, 408, 410, 429);
    private static final double SPATIAL_CELL_DEGREES = 2.0;
    private static final String POI_KEY_REGEX =
            "^(tourism|amenity|natural|historic|leisure|shop|craft|man_made|waterway|boundary|railway|aeroway|public_transport|aerialway)$";

    private final OpenDataHttp http;
    private final EnrichmentProperties properties;
    private final OverpassRequestBudget budget;

    OverpassPoiClient(
            RestClient.Builder builder,
            EnrichmentProperties properties,
            OverpassRequestBudget budget) {
        this.http = new OpenDataHttp(builder, properties.wikimediaUserAgent());
        this.properties = properties;
        this.budget = budget;
    }

    List<List<AnchoredEnrichmentTarget>> partitionIntoBatches(
            List<AnchoredEnrichmentTarget> targets) {
        if (targets.isEmpty()) {
            return List.of();
        }
        int batchSize =
                Math.min(
                        Math.max(1, properties.batchSize()),
                        Math.max(1, properties.overpassMaxClausesPerRequest()));
        Map<SpatialCell, List<AnchoredEnrichmentTarget>> byCell =
                targets.stream().collect(Collectors.groupingBy(OverpassPoiClient::spatialCellOf));
        return byCell.entrySet().stream()
                .sorted(Map.Entry.<SpatialCell, List<AnchoredEnrichmentTarget>>comparingByKey())
                .flatMap(entry -> sliceIntoChunks(entry.getValue(), batchSize))
                .toList();
    }

    List<OpenPoiCandidate> fetchBatch(List<AnchoredEnrichmentTarget> batch) {
        if (batch.isEmpty()) {
            return List.of();
        }
        if (!budget.tryAcquire()) {
            throw new OpenDataHttp.RateLimitedException(EnrichmentProvider.OVERPASS);
        }
        String encodedBody =
                "data=" + URLEncoder.encode(buildOverpassQuery(batch), StandardCharsets.UTF_8);
        return postToMirrors(properties.resolvedOverpassEndpoints(), encodedBody);
    }

    private List<OpenPoiCandidate> postToMirrors(List<String> endpoints, String encodedBody) {
        int lastIndex = endpoints.size() - 1;
        for (int i = 0; i < lastIndex; i++) {
            String endpoint = endpoints.get(i);
            try {
                return parseResponse(http.postForm(endpoint, encodedBody));
            } catch (RestClientException | OpenDataResponseException ex) {
                if (!isFailoverEligible(ex)) {
                    throw ex;
                }
                LOG.warn(
                        "Overpass mirror {} failed ({}); trying next mirror",
                        endpoint,
                        Objects.requireNonNullElse(ex.getMessage(), ex.getClass().getSimpleName()));
            }
        }
        return postToFinalMirror(endpoints.get(lastIndex), encodedBody);
    }

    private List<OpenPoiCandidate> postToFinalMirror(String endpoint, String encodedBody) {
        try {
            return parseResponse(http.postForm(endpoint, encodedBody));
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == HTTP_TOO_MANY_REQUESTS) {
                throw new OpenDataHttp.RateLimitedException(EnrichmentProvider.OVERPASS);
            }
            throw ex;
        }
    }

    private static boolean isFailoverEligible(RuntimeException ex) {
        if (ex instanceof HttpClientErrorException clientError) {
            return FAILOVER_CLIENT_STATUSES.contains(clientError.getStatusCode().value());
        }
        return ex instanceof ResourceAccessException
                || ex instanceof HttpServerErrorException
                || ex instanceof OpenDataResponseException;
    }

    static String buildOverpassQuery(List<AnchoredEnrichmentTarget> batch) {
        String clauses =
                batch.stream()
                        .map(OverpassPoiClient::buildTargetClause)
                        .collect(Collectors.joining());
        return "[out:json][timeout:15];(" + clauses + ");out center tags;";
    }

    static List<OpenPoiCandidate> parseResponse(JsonNode root) {
        if (root.isMissingNode() || !root.isObject()) {
            throw new OpenDataHttp.MalformedResponseException("Blank Overpass response");
        }
        JsonNode elements = root.path("elements");
        String remark = root.path("remark").asString("");
        if (!elements.isArray()) {
            if (remark.isBlank()) {
                throw new OpenDataHttp.MalformedResponseException(
                        "Missing elements array in Overpass response");
            }
            throw new OpenDataHttp.OpenDataResponseException(
                    "Overpass remark indicates error: " + remark);
        }
        if (elements.isEmpty()) {
            String lowerRemark = remark.toLowerCase(Locale.ROOT);
            if (lowerRemark.contains("error") || lowerRemark.contains("timed out")) {
                throw new OpenDataHttp.OpenDataResponseException(
                        "Overpass remark indicates error: " + remark);
            }
            return List.of();
        }
        return StreamSupport.stream(elements.spliterator(), false)
                .map(OverpassPoiClient::parseElement)
                .flatMap(Optional::stream)
                .toList();
    }

    private static Optional<OpenPoiCandidate> parseElement(JsonNode element) {
        String type = TextNormalizer.trimToNull(element.path("type").asString(""));
        long id = element.path("id").asLong(-1L);
        if (type == null || id <= 0) {
            return Optional.empty();
        }
        Optional<GeoPoint> coordinates = extractCoordinates(element);
        if (coordinates.isEmpty()) {
            return Optional.empty();
        }
        Map<String, String> tags = extractTags(element.path("tags"));
        String name =
                OpenDataHttp.firstNonBlank(
                        tags.get("name"),
                        tags.get("name:en"),
                        tags.get("int_name"),
                        tags.get("alt_name"),
                        tags.get("short_name"));
        if (name == null) {
            return Optional.empty();
        }
        String cityName =
                OpenDataHttp.firstNonBlank(
                        tags.get("addr:city"),
                        tags.get("addr:town"),
                        tags.get("addr:village"),
                        tags.get("is_in:city"));
        String countryCode =
                Optional.ofNullable(tags.get("addr:country"))
                        .map(TextNormalizer::trimToNull)
                        .map(code -> code.toUpperCase(Locale.ROOT))
                        .orElse(null);
        String openingHours = TextNormalizer.trimToNull(tags.get("opening_hours"));
        return Optional.of(
                new OpenPoiCandidate(
                        type + "/" + id,
                        name,
                        coordinates.get(),
                        tags,
                        cityName,
                        countryCode,
                        openingHours));
    }

    private static Optional<GeoPoint> extractCoordinates(JsonNode element) {
        JsonNode center = element.path("center");
        return OpenDataHttp.validPoint(element.get("lat"), element.get("lon"))
                .or(() -> OpenDataHttp.validPoint(center.get("lat"), center.get("lon")));
    }

    private static Map<String, String> extractTags(JsonNode tagsNode) {
        if (!tagsNode.isObject()) {
            return Map.of();
        }
        return tagsNode.properties().stream()
                .filter(entry -> entry.getValue().isString())
                .map(entry ->
                        Map.entry(
                                entry.getKey(),
                                Objects.requireNonNullElse(entry.getValue().stringValue(), "")))
                .filter(entry -> !entry.getValue().isBlank())
                .collect(
                        Collectors.toUnmodifiableMap(
                                Map.Entry::getKey, Map.Entry::getValue, (a, _) -> a));
    }

    private static String buildTargetClause(AnchoredEnrichmentTarget target) {
        return String.format(
                Locale.ROOT,
                "nwr(around:%.0f,%s,%s)[\"name\"][~\"%s\"~\".\"];",
                OpenPoiMatcher.fetchRadiusMeters(target.coordSource()),
                OpenDataHttp.formatCoordinate(target.coordinates().latitude()),
                OpenDataHttp.formatCoordinate(target.coordinates().longitude()),
                POI_KEY_REGEX);
    }

    private static SpatialCell spatialCellOf(AnchoredEnrichmentTarget target) {
        int latBucket = (int) Math.floor(target.coordinates().latitude() / SPATIAL_CELL_DEGREES);
        int lngBucket = (int) Math.floor(target.coordinates().longitude() / SPATIAL_CELL_DEGREES);
        return new SpatialCell(latBucket, lngBucket);
    }

    private static Stream<List<AnchoredEnrichmentTarget>> sliceIntoChunks(
            List<AnchoredEnrichmentTarget> items, int chunkSize) {
        return IntStream.iterate(0, i -> i < items.size(), i -> i + chunkSize)
                .mapToObj(start -> items.subList(start, Math.min(start + chunkSize, items.size())));
    }

    private record SpatialCell(int latBucket, int lngBucket) implements Comparable<SpatialCell> {

        @Override
        public int compareTo(SpatialCell other) {
            int byLat = Integer.compare(latBucket, other.latBucket);
            return byLat != 0 ? byLat : Integer.compare(lngBucket, other.lngBucket);
        }
    }
}
