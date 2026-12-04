package com.meanderatlas.atlas.domain.cities;

import com.meanderatlas.shared.GeoPoint;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

public final class GeonamesCitiesParser {

    private static final int COLUMN_COUNT = 8;
    private static final int GEOID_COLUMN = 0;
    private static final int NAME_COLUMN = 1;
    private static final int ASCIINAME_COLUMN = 2;
    private static final int COUNTRY_COLUMN = 3;
    private static final int ADMIN1_COLUMN = 4;
    private static final int LAT_COLUMN = 5;
    private static final int LNG_COLUMN = 6;
    private static final int POPULATION_COLUMN = 7;
    private static final String COLUMNS_HEADER =
            "geoname_id\tname\tasciiname\tcountry_code\tadmin1_code\tlat\tlng\tpopulation";

    private GeonamesCitiesParser() {}

    public static List<City> parseFile(Path file) throws IOException {
        return parseText(Files.readString(file, StandardCharsets.UTF_8));
    }

    static List<City> parseText(String text) {
        List<String> lines = text.lines().filter(line -> !line.isBlank()).toList();
        if (lines.isEmpty()) {
            return List.of();
        }
        requireHeader(lines.getFirst());
        return IntStream.range(1, lines.size())
                .mapToObj(index -> parseRow(lines.get(index), index + 1))
                .toList();
    }

    private static void requireHeader(String headerLine) {
        if (!COLUMNS_HEADER.contentEquals(headerLine.trim())) {
            throw new IllegalArgumentException(
                    "Unexpected GeoNames cities header: " + headerLine.trim());
        }
    }

    private static City parseRow(String line, int lineNumber) {
        String[] columns = line.split("\t", -1);
        if (columns.length != COLUMN_COUNT) {
            throw new IllegalArgumentException(
                    rowMessage(lineNumber, "expected " + COLUMN_COUNT + " tab-separated columns"));
        }
        return new City(
                parseLongColumn(columns[GEOID_COLUMN], lineNumber),
                nonBlankColumn(columns[NAME_COLUMN], lineNumber),
                nonBlankColumn(columns[ASCIINAME_COLUMN], lineNumber),
                nonBlankColumn(columns[COUNTRY_COLUMN], lineNumber),
                nullableColumn(columns[ADMIN1_COLUMN]),
                parseLocation(columns[LAT_COLUMN], columns[LNG_COLUMN], lineNumber),
                parseIntColumn(columns[POPULATION_COLUMN], lineNumber));
    }

    private static GeoPoint parseLocation(String lat, String lng, int lineNumber) {
        try {
            return new GeoPoint(Double.parseDouble(lat.trim()), Double.parseDouble(lng.trim()));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    rowMessage(lineNumber, "invalid coordinates: " + lat + ", " + lng));
        }
    }

    private static long parseLongColumn(String raw, int lineNumber) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    rowMessage(lineNumber, "invalid integer: " + raw.trim()));
        }
    }

    private static int parseIntColumn(String raw, int lineNumber) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    rowMessage(lineNumber, "invalid integer: " + raw.trim()));
        }
    }

    private static String nonBlankColumn(String raw, int lineNumber) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(rowMessage(lineNumber, "blank required column"));
        }
        return trimmed;
    }

    private static @Nullable String nullableColumn(String raw) {
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String rowMessage(int lineNumber, String reason) {
        return "Invalid GeoNames cities row at line " + lineNumber + ": " + reason;
    }
}
