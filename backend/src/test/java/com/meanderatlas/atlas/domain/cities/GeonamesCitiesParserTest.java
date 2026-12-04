package com.meanderatlas.atlas.domain.cities;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GeonamesCitiesParserTest {

    @Test
    void parsesFixtureRowsWithDiacriticsAndNegativeCoordinates() {
        List<City> cities = GeonamesCitiesParser.parseText(CityTestData.CITIES_TSV);

        assertThat(cities).hasSize(6);
        City krakow = cities.getFirst();
        assertThat(krakow.name()).isEqualTo("Kraków");
        assertThat(krakow.asciiname()).isEqualTo("Krakow");
        assertThat(krakow.countryCode()).isEqualTo("PL");
        assertThat(krakow.admin1Code()).isEqualTo("30");
        assertThat(krakow.location().latitude()).isEqualTo(50.0614);
        assertThat(krakow.location().longitude()).isEqualTo(19.9366);
        assertThat(krakow.population()).isEqualTo(779115);
        City parisTx =
                cities.stream()
                        .filter(city -> city.countryCode().equals("US"))
                        .findFirst()
                        .orElseThrow();
        assertThat(parisTx.location().longitude()).isNegative();
        assertThat(cities.stream().filter(city -> city.name().equals("Paris"))).hasSize(2);
    }

    @Test
    void skipsBlankLines() {
        List<City> cities = GeonamesCitiesParser.parseText(CityTestData.CITIES_TSV + "\n\n");

        assertThat(cities).hasSize(6);
    }

    @Test
    void roundTripsThroughTempDirFile(@TempDir Path tempDir) throws IOException {
        CityTestData.writeCitiesTsv(tempDir);

        List<City> cities =
                GeonamesCitiesParser.parseFile(tempDir.resolve("geonames-cities15000.tsv"));

        assertThat(cities)
                .containsExactly(
                        CityTestData.KRAKOW,
                        CityTestData.WARSAW,
                        CityTestData.PARIS_FR,
                        CityTestData.PARIS_TX,
                        CityTestData.SAMARKAND,
                        CityTestData.COPENHAGEN);
    }

    @Test
    void rejectsUnexpectedHeader() {
        assertThatThrownBy(() -> GeonamesCitiesParser.parseText(CityTestData.unexpectedHeaderTsv()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unexpected GeoNames cities header");
    }

    @Test
    void rejectsWrongColumnCountWithLineNumber() {
        assertThatThrownBy(() -> GeonamesCitiesParser.parseText(CityTestData.wrongColumnCountTsv()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("line 2")
                .hasMessageContaining("tab-separated columns");
    }

    @Test
    void rejectsInvalidCoordinatesWithLineNumber() {
        assertThatThrownBy(
                        () -> GeonamesCitiesParser.parseText(CityTestData.invalidCoordinatesTsv()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("line 2")
                .hasMessageContaining("invalid coordinates");
    }

    @Test
    void returnsEmptyForBlankText() {
        assertThat(GeonamesCitiesParser.parseText("")).isEmpty();
        assertThat(GeonamesCitiesParser.parseText("\n \n")).isEmpty();
    }
}
