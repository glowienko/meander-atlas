package com.meanderatlas.ingestion.domain.timeline;

import com.meanderatlas.ingestion.domain.JsonValues;
import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.shared.CoordinateTextParser;
import com.meanderatlas.shared.GeoPoint;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.StreamSupport;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class TimelineParser {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final String FIELD_PROBABILITY = "probability";

    private TimelineParser() {}

    public static List<ParsedTimelineVisit> parse(Path jsonFile) throws IOException {
        Objects.requireNonNull(jsonFile, "jsonFile must not be null");
        return parse(jsonFile.toString(), Files.readString(jsonFile, StandardCharsets.UTF_8));
    }

    public static List<ParsedTimelineVisit> parse(String sourceFile, String json) {
        Objects.requireNonNull(sourceFile, "sourceFile must not be null");
        Objects.requireNonNull(json, "json must not be null");

        JsonNode segments =
                JSON_MAPPER.readTree(TextNormalizer.stripBom(json)).path("semanticSegments");
        if (!segments.isArray()) {
            return List.of();
        }
        return StreamSupport.stream(segments.spliterator(), false)
                .flatMap(segment -> parseVisitSegment(sourceFile, segment).stream())
                .toList();
    }

    public static Optional<GeoPoint> parseDegreeLatLng(@Nullable String rawLatLng) {
        return CoordinateTextParser.parseDecimalDegrees(rawLatLng);
    }

    private static Optional<ParsedTimelineVisit> parseVisitSegment(
            String sourceFile, JsonNode segment) {
        JsonNode visit = segment.path("visit");
        if (!visit.isObject()) {
            return Optional.empty();
        }
        Instant startTime =
                JsonValues.parseInstant(JsonValues.textOrNull(segment.path("startTime")));
        Instant endTime = JsonValues.parseInstant(JsonValues.textOrNull(segment.path("endTime")));
        if (startTime == null || endTime == null) {
            return Optional.empty();
        }
        JsonNode topCandidate = visit.path("topCandidate");
        String rawLatLng = JsonValues.textOrNull(topCandidate.path("placeLocation").path("latLng"));
        return parseDegreeLatLng(rawLatLng)
                .map(coords ->
                        new ParsedTimelineVisit(
                                sourceFile,
                                JsonValues.textOrNull(topCandidate.path("placeId")),
                                coords,
                                startTime,
                                endTime,
                                JsonValues.textOrNull(topCandidate.path("semanticType")),
                                JsonValues.doubleOrNull(visit.path(FIELD_PROBABILITY)),
                                JsonValues.doubleOrNull(topCandidate.path(FIELD_PROBABILITY))));
    }
}
