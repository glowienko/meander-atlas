package com.meanderatlas.atlas.domain.cities;

import com.meanderatlas.shared.GeoPoint;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CityTestData {

    public static final String CITIES_TSV =
            """
            geoname_id\tname\tasciiname\tcountry_code\tadmin1_code\tlat\tlng\tpopulation
            3094802\tKraków\tKrakow\tPL\t30\t50.0614\t19.9366\t779115
            756135\tWarszawa\tWarsaw\tPL\t14\t52.2297\t21.0122\t1864000
            2988507\tParis\tParis\tFR\t11\t48.8566\t2.3522\t2138551
            4717560\tParis\tParis\tUS\t48\t33.6607\t-95.5555\t24696
            1216445\tSamarkand\tSamarkand\tUZ\t40\t39.6542\t66.9597\t503544
            2618425\tCopenhagen\tCopenhagen\tDK\t18\t55.6759\t12.5655\t1370100
            """;

    public static final City KRAKOW =
            new City(
                    3094802,
                    "Kraków",
                    "Krakow",
                    "PL",
                    "30",
                    new GeoPoint(50.0614, 19.9366),
                    779115);

    public static final City WARSAW =
            new City(
                    756135,
                    "Warszawa",
                    "Warsaw",
                    "PL",
                    "14",
                    new GeoPoint(52.2297, 21.0122),
                    1864000);

    public static final City PARIS_FR =
            new City(2988507, "Paris", "Paris", "FR", "11", new GeoPoint(48.8566, 2.3522), 2138551);

    public static final City PARIS_TX =
            new City(4717560, "Paris", "Paris", "US", "48", new GeoPoint(33.6607, -95.5555), 24696);

    public static final City SAMARKAND =
            new City(
                    1216445,
                    "Samarkand",
                    "Samarkand",
                    "UZ",
                    "40",
                    new GeoPoint(39.6542, 66.9597),
                    503544);

    public static final City COPENHAGEN =
            new City(
                    2618425,
                    "Copenhagen",
                    "Copenhagen",
                    "DK",
                    "18",
                    new GeoPoint(55.6759, 12.5655),
                    1370100);

    public static final String CITIES_FILE_NAME = "geonames-cities15000.tsv";

    private CityTestData() {}

    public static void writeCitiesTsv(Path dir) throws IOException {
        Files.writeString(dir.resolve(CITIES_FILE_NAME), CITIES_TSV, StandardCharsets.UTF_8);
    }

    public static String invalidCoordinatesTsv() {
        return headerRow() + "999\tNowhere\tNowhere\tXX\t\t999.0\t0.0\t100\n";
    }

    public static String wrongColumnCountTsv() {
        return headerRow() + "999\tNowhere\tNowhere\n";
    }

    public static String unexpectedHeaderTsv() {
        return "geoname_id\tname\tcountry_code\n999\tNowhere\tXX\n";
    }

    private static String headerRow() {
        return CITIES_TSV.lines().findFirst().orElseThrow() + "\n";
    }
}
