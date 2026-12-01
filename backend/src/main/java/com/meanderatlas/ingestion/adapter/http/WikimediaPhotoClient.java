package com.meanderatlas.ingestion.adapter.http;

import com.meanderatlas.ingestion.application.EnrichmentProperties;
import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.PhotoLookupResult;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiMatcher;
import com.meanderatlas.shared.GeoPoint;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.jspecify.annotations.Nullable;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import tools.jackson.databind.JsonNode;

class WikimediaPhotoClient {

    private static final String UPLOAD_WIKIMEDIA_PREFIX = "https://upload.wikimedia.org/";
    private static final String REST_V1_SUFFIX = "/api/rest_v1";
    private static final String DEFAULT_GEOSEARCH_LANG = "en";
    private static final int THUMB_WIDTH_PX = 640;
    private static final int GEOSEARCH_RADIUS_METERS = 250;
    private static final int GEOSEARCH_LIMIT = 3;
    private static final int GEOSEARCH_THUMB_SIZE_PX = 800;
    private static final double GEOSEARCH_MAX_MATCH_DISTANCE_METERS = 100.0;
    private static final double GEOSEARCH_MIN_TITLE_SIMILARITY = 0.85;
    private static final int MIN_DISTINCTIVE_TOKEN_LENGTH = 4;
    private static final Set<String> GENERIC_VENUE_TOKENS =
            Set.of(
                    "park",
                    "cafe",
                    "coffee",
                    "church",
                    "hotel",
                    "hostel",
                    "restaurant",
                    "museum",
                    "square",
                    "station",
                    "bar",
                    "pub",
                    "market",
                    "castle",
                    "palace",
                    "bridge",
                    "beach",
                    "garden",
                    "basilica",
                    "cathedral",
                    "tower",
                    "gate",
                    "monument",
                    "rynek",
                    "kosciol",
                    "kawiarnia",
                    "zamek",
                    "plac",
                    "muzeum",
                    "restauracja",
                    "dworzec");
    private static final Pattern WIKIPEDIA_LANG_PATTERN =
            Pattern.compile("^[a-z]{2,12}(?:-[a-z]+)?$");
    private static final Pattern WIKIDATA_QID_PATTERN = Pattern.compile("^Q[0-9]+$");

    private final OpenDataHttp http;
    private final EnrichmentProperties properties;

    WikimediaPhotoClient(RestClient.Builder builder, EnrichmentProperties properties) {
        this.http = new OpenDataHttp(builder, properties.wikimediaUserAgent());
        this.properties = properties;
    }

    PhotoLookupResult resolve(Map<String, String> tags) {
        if (tags.isEmpty()) {
            return new PhotoLookupResult(null, null);
        }
        return resolveFromCommons(tags.get("wikimedia_commons"))
                .or(() -> resolveFromWikipedia(tags.get("wikipedia")))
                .or(() -> resolveFromWikidata(tags.get("wikidata")))
                .or(() -> resolveFromImageTag(tags.get("image")))
                .orElse(new PhotoLookupResult(null, null));
    }

    PhotoLookupResult resolveByGeosearch(List<String> candidateNames, GeoPoint coordinates) {
        List<String> normalizedNames =
                candidateNames.stream()
                        .map(TextNormalizer::trimToNull)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
        if (normalizedNames.isEmpty()) {
            return new PhotoLookupResult(null, null);
        }
        String actionApiUrl =
                resolveWikipediaActionApiUrl(
                        properties.wikipediaRestUrlTemplate(), DEFAULT_GEOSEARCH_LANG);
        return findMatchingGeosearchPage(actionApiUrl, normalizedNames, coordinates)
                .flatMap(hit -> fetchPageImageThumbnail(actionApiUrl, hit))
                .orElse(new PhotoLookupResult(null, null));
    }

    static String resolveWikipediaActionApiUrl(String restUrlTemplate, String lang) {
        String expanded = restUrlTemplate.replace("{lang}", lang);
        String trimmed =
                expanded.endsWith("/") ? expanded.substring(0, expanded.length() - 1) : expanded;
        if (trimmed.endsWith(REST_V1_SUFFIX)) {
            return trimmed.substring(0, trimmed.length() - REST_V1_SUFFIX.length()) + "/w/api.php";
        }
        return trimmed + "/w/api.php";
    }

    static boolean isSafeWikimediaUrl(@Nullable String url) {
        return url != null
                && !url.isBlank()
                && !url.contains(" ")
                && url.startsWith(UPLOAD_WIKIMEDIA_PREFIX);
    }

    static OptionalDouble confidentTitleMatchScore(String candidateName, String wikiTitle) {
        String normCandidate = OpenPoiMatcher.normalizeTitle(candidateName);
        String normWiki = OpenPoiMatcher.normalizeTitle(wikiTitle);
        if (normCandidate.isEmpty() || normWiki.isEmpty()) {
            return OptionalDouble.empty();
        }
        List<String> candidateTokens = splitTokens(normCandidate);
        List<String> wikiTokens = splitTokens(normWiki);
        if (normCandidate.equals(normWiki)) {
            boolean singleGeneric =
                    candidateTokens.size() == 1 && GENERIC_VENUE_TOKENS.contains(normCandidate);
            return singleGeneric ? OptionalDouble.empty() : OptionalDouble.of(1.0);
        }
        if (candidateTokens.size() < 2 || wikiTokens.size() < 2) {
            return OptionalDouble.empty();
        }
        double score = OpenPoiMatcher.titleSimilarity(normCandidate, normWiki);
        if (score < GEOSEARCH_MIN_TITLE_SIMILARITY
                || !sharesDistinctiveToken(candidateTokens, wikiTokens)) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(score);
    }

    private Optional<GeosearchHit> findMatchingGeosearchPage(
            String actionApiUrl, List<String> candidateNames, GeoPoint coordinates) {
        URI uri =
                UriComponentsBuilder.fromUriString(actionApiUrl)
                        .queryParam("action", "query")
                        .queryParam("list", "geosearch")
                        .queryParam(
                                "gscoord",
                                OpenDataHttp.formatCoordinate(coordinates.latitude())
                                        + "|"
                                        + OpenDataHttp.formatCoordinate(coordinates.longitude()))
                        .queryParam("gsradius", GEOSEARCH_RADIUS_METERS)
                        .queryParam("gslimit", GEOSEARCH_LIMIT)
                        .queryParam("format", "json")
                        .build()
                        .encode()
                        .toUri();
        JsonNode hits = http.get(uri).path("query").path("geosearch");
        if (!hits.isArray() || hits.isEmpty()) {
            return Optional.empty();
        }
        return StreamSupport.stream(hits.spliterator(), false)
                .map(node -> parseGeosearchHit(node, candidateNames))
                .flatMap(Optional::stream)
                .min(
                        Comparator.comparingDouble(GeosearchHit::similarity)
                                .reversed()
                                .thenComparingDouble(GeosearchHit::distanceMeters)
                                .thenComparingLong(GeosearchHit::pageId));
    }

    private static Optional<GeosearchHit> parseGeosearchHit(
            JsonNode node, List<String> candidateNames) {
        long pageId = node.path("pageid").asLong(-1L);
        String title = TextNormalizer.trimToNull(node.path("title").asString(""));
        double distanceMeters = node.path("dist").asDouble(Double.MAX_VALUE);
        if (pageId <= 0 || title == null || distanceMeters > GEOSEARCH_MAX_MATCH_DISTANCE_METERS) {
            return Optional.empty();
        }
        return candidateNames.stream()
                .map(name -> confidentTitleMatchScore(name, title))
                .filter(OptionalDouble::isPresent)
                .mapToDouble(OptionalDouble::getAsDouble)
                .max()
                .stream()
                .mapToObj(score -> new GeosearchHit(pageId, distanceMeters, score))
                .findFirst();
    }

    private static List<String> splitTokens(String normalized) {
        return Arrays.stream(normalized.split(" ")).filter(token -> !token.isEmpty()).toList();
    }

    private static boolean sharesDistinctiveToken(
            List<String> candidateTokens, List<String> wikiTokens) {
        return candidateTokens.stream()
                .filter(token -> token.length() >= MIN_DISTINCTIVE_TOKEN_LENGTH)
                .filter(token -> !GENERIC_VENUE_TOKENS.contains(token))
                .anyMatch(wikiTokens::contains);
    }

    private Optional<PhotoLookupResult> fetchPageImageThumbnail(
            String actionApiUrl, GeosearchHit hit) {
        URI uri =
                UriComponentsBuilder.fromUriString(actionApiUrl)
                        .queryParam("action", "query")
                        .queryParam("pageids", hit.pageId())
                        .queryParam("prop", "pageimages")
                        .queryParam("pithumbsize", GEOSEARCH_THUMB_SIZE_PX)
                        .queryParam("format", "json")
                        .queryParam("formatversion", "2")
                        .build()
                        .encode()
                        .toUri();
        return pageNodes(http.get(uri))
                .map(node -> node.path("thumbnail").path("source").asString(""))
                .filter(WikimediaPhotoClient::isSafeWikimediaUrl)
                .findFirst()
                .map(url -> new PhotoLookupResult(url, "wikipedia_geosearch"));
    }

    private Optional<PhotoLookupResult> resolveFromCommons(@Nullable String rawCommons) {
        String title = TextNormalizer.trimToNull(rawCommons);
        if (title == null) {
            return Optional.empty();
        }
        if (title.toLowerCase(Locale.ROOT).startsWith("category:")) {
            return Optional.empty();
        }
        String normalizedTitle =
                title.toLowerCase(Locale.ROOT).startsWith("file:") ? title : "File:" + title;
        URI uri =
                UriComponentsBuilder.fromUriString(properties.wikimediaCommonsApiUrl())
                        .queryParam("action", "query")
                        .queryParam("titles", normalizedTitle)
                        .queryParam("prop", "imageinfo")
                        .queryParam("iiprop", "url")
                        .queryParam("iiurlwidth", THUMB_WIDTH_PX)
                        .queryParam("format", "json")
                        .queryParam("formatversion", "2")
                        .build()
                        .encode()
                        .toUri();
        return parseCommonsImageInfo(http.get(uri), "wikimedia_commons");
    }

    private Optional<PhotoLookupResult> resolveFromWikipedia(@Nullable String rawWikipedia) {
        String trimmed = TextNormalizer.trimToNull(rawWikipedia);
        if (trimmed == null) {
            return Optional.empty();
        }
        int colon = trimmed.indexOf(':');
        if (colon <= 0 || colon >= trimmed.length() - 1) {
            return Optional.empty();
        }
        String lang = trimmed.substring(0, colon).trim().toLowerCase(Locale.ROOT);
        String pageTitle = trimmed.substring(colon + 1).trim().replace(' ', '_');
        if (!WIKIPEDIA_LANG_PATTERN.matcher(lang).matches() || pageTitle.isEmpty()) {
            return Optional.empty();
        }
        String baseTemplate = properties.wikipediaRestUrlTemplate().replace("{lang}", lang);
        String normalizedBase =
                baseTemplate.endsWith("/")
                        ? baseTemplate.substring(0, baseTemplate.length() - 1)
                        : baseTemplate;
        String encodedTitle = UriUtils.encodePathSegment(pageTitle, StandardCharsets.UTF_8);
        URI uri = URI.create(normalizedBase + "/page/summary/" + encodedTitle);
        JsonNode root = http.get(uri);
        return Optional.ofNullable(
                        firstSafeUrl(
                                root.path("thumbnail").path("source").asString(""),
                                root.path("originalimage").path("source").asString("")))
                .map(url -> new PhotoLookupResult(url, "wikipedia"));
    }

    private Optional<PhotoLookupResult> resolveFromWikidata(@Nullable String rawWikidata) {
        String qid = TextNormalizer.trimToNull(rawWikidata);
        if (qid == null || !WIKIDATA_QID_PATTERN.matcher(qid).matches()) {
            return Optional.empty();
        }
        URI uri =
                UriComponentsBuilder.fromUriString(properties.wikidataApiUrl())
                        .queryParam("action", "wbgetentities")
                        .queryParam("ids", qid)
                        .queryParam("props", "claims")
                        .queryParam("format", "json")
                        .build()
                        .encode()
                        .toUri();
        String filename =
                TextNormalizer.trimToNull(
                        http.get(uri)
                                .path("entities")
                                .path(qid)
                                .path("claims")
                                .path("P18")
                                .path(0)
                                .path("mainsnak")
                                .path("datavalue")
                                .path("value")
                                .asString(""));
        return Optional.ofNullable(filename)
                .flatMap(name -> resolveFromCommons("File:" + name))
                .map(result -> new PhotoLookupResult(result.photoUrl(), "wikidata"));
    }

    private Optional<PhotoLookupResult> resolveFromImageTag(@Nullable String rawImage) {
        String trimmed = TextNormalizer.trimToNull(rawImage);
        if (trimmed == null) {
            return Optional.empty();
        }
        if (isSafeWikimediaUrl(trimmed)) {
            return Optional.of(new PhotoLookupResult(trimmed, "osm_image"));
        }
        if (trimmed.toLowerCase(Locale.ROOT).startsWith("file:")) {
            return resolveFromCommons(trimmed);
        }
        return Optional.empty();
    }

    private static Optional<PhotoLookupResult> parseCommonsImageInfo(JsonNode root, String source) {
        return pageNodes(root)
                .map(WikimediaPhotoClient::extractImageInfoUrl)
                .flatMap(Optional::stream)
                .findFirst()
                .map(url -> new PhotoLookupResult(url, source));
    }

    private static Stream<JsonNode> pageNodes(JsonNode root) {
        JsonNode pages = root.path("query").path("pages");
        return pages.isArray()
                ? StreamSupport.stream(pages.spliterator(), false)
                : pages.properties().stream().map(Map.Entry::getValue);
    }

    private static Optional<String> extractImageInfoUrl(JsonNode pageNode) {
        JsonNode first = pageNode.path("imageinfo").path(0);
        return Optional.ofNullable(
                firstSafeUrl(first.path("thumburl").asString(""), first.path("url").asString("")));
    }

    private static @Nullable String firstSafeUrl(String primary, String secondary) {
        if (isSafeWikimediaUrl(primary)) {
            return primary;
        }
        return isSafeWikimediaUrl(secondary) ? secondary : null;
    }

    private record GeosearchHit(long pageId, double distanceMeters, double similarity) {}
}
