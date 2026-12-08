package com.meanderatlas.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class CoordinateTextParserTest {

    private static final double TOLERANCE = 1e-6;

    @Test
    void parsesDmsDmAndDecimalCoordinateTitlesIncludingUnicodePrimes() {
        assertParses("47°55'12.3\"N 106°54'19.8\"E", 47.9200833, 106.9055);
        assertParses("47°55′12.3″N, 106°54′19.8″E", 47.9200833, 106.9055);
        assertParses("47°55’12.3”N\u00A0106°54’19.8”E", 47.9200833, 106.9055);
        assertParses("47°55'12,3\"N 106°54'19,8\"E", 47.9200833, 106.9055);
        assertParses("N 47° 55' 12.3\", E 106° 54' 19.8\"", 47.9200833, 106.9055);
        assertParses("N 47° 55' 12.3\" E 106° 54' 19.8\"", 47.9200833, 106.9055);
        assertParses("S 13° 09' 47.3\"; W 72° 32' 41.9\"", -13.1631389, -72.5449722);
        assertParses("S 13° 09' 47.3\" W 72° 32' 41.9\"", -13.1631389, -72.5449722);
        assertParses("N 47°55.205' E 106°54.330'", 47.9200833, 106.9055);
        assertParses("s 47°55.205' e 106°54.330'", -47.9200833, 106.9055);
        assertParses("N47°55'12.3\" E106°54'19.8\"", 47.9200833, 106.9055);
        assertParses("47°55.205'N 106°54.330'E", 47.9200833, 106.9055);
        assertParses("47.9201° N, 106.9055° E", 47.9201, 106.9055);
        assertParses("47.9201, 106.9055", 47.9201, 106.9055);
        assertParses("-13.1631412, -72.5449629", -13.1631412, -72.5449629);
        assertParses("47.9201°, 106.9055°", 47.9201, 106.9055);
    }

    @Test
    void rejectsNonCoordinateTitlesNullIslandAndOutOfRangeValues() {
        assertThat(CoordinateTextParser.parse(null)).isEmpty();
        assertThat(CoordinateTextParser.parse("")).isEmpty();
        assertThat(CoordinateTextParser.parse("   ")).isEmpty();
        assertThat(CoordinateTextParser.parse("Route 66")).isEmpty();
        assertThat(CoordinateTextParser.parse("101 Restaurant")).isEmpty();
        assertThat(CoordinateTextParser.parse("12, 34")).isEmpty();
        assertThat(CoordinateTextParser.parse("360° Skybar")).isEmpty();
        assertThat(CoordinateTextParser.parse("Platform 9 3/4")).isEmpty();
        assertThat(CoordinateTextParser.parse("0.0, 0.0")).isEmpty();
        assertThat(CoordinateTextParser.parse("0°0'0\"N 0°0'0\"E")).isEmpty();
        assertThat(CoordinateTextParser.parse("90.1, 10.0")).isEmpty();
        assertThat(CoordinateTextParser.parse("10.0, 180.1")).isEmpty();
        assertThat(CoordinateTextParser.parse("47°60'12\"N 106°54'19\"E")).isEmpty();
        assertThat(CoordinateTextParser.parse("47°55'60\"N 106°54'19\"E")).isEmpty();
        assertThat(CoordinateTextParser.parse("47.5°55'12\"N 106°54'19\"E")).isEmpty();
        assertThat(CoordinateTextParser.parse("47°55.5'12\"N 106°54'19\"E")).isEmpty();
        assertThat(CoordinateTextParser.parse("47°55'12\"N 106°54'19\"N")).isEmpty();
        assertThat(CoordinateTextParser.parse("N47°55'12\"N 106°54'19\"E")).isEmpty();
    }

    @Test
    void parsesDecimalDegreePairsIncludingIntegerDegrees() {
        assertThat(CoordinateTextParser.parseDecimalDegrees("-33.8567844°, 151.2152967°"))
                .contains(new GeoPoint(-33.8567844, 151.2152967));
        assertThat(CoordinateTextParser.parseDecimalDegrees("50, 20"))
                .contains(new GeoPoint(50.0, 20.0));
        assertThat(CoordinateTextParser.parseDecimalDegrees(" 50.054049 , 19.935412 "))
                .contains(new GeoPoint(50.054049, 19.935412));
        assertThat(CoordinateTextParser.parseDecimalDegrees("0, 0")).isEmpty();
        assertThat(CoordinateTextParser.parseDecimalDegrees("95.0, 10.0")).isEmpty();
        assertThat(CoordinateTextParser.parseDecimalDegrees("not-a-coord")).isEmpty();
        assertThat(CoordinateTextParser.parseDecimalDegrees(null)).isEmpty();
        assertThat(CoordinateTextParser.parseDecimalDegrees("")).isEmpty();
    }

    @Test
    void recognizesCoordinateOnlyTextForPrefixDmsDecimalPairsAndPlainNumbers() {
        assertThat(CoordinateTextParser.isCoordinateOnlyText("N 50° 03' 41.2\", E 19° 56' 14.8\""))
                .isTrue();
        assertThat(CoordinateTextParser.isCoordinateOnlyText("52.226346,5.177603")).isTrue();
        assertThat(CoordinateTextParser.isCoordinateOnlyText("50, 20")).isTrue();
        assertThat(CoordinateTextParser.isCoordinateOnlyText("47°55'12.3\"N 106°54'19.8\"E"))
                .isTrue();
        assertThat(CoordinateTextParser.isCoordinateOnlyText("Route 66")).isFalse();
        assertThat(CoordinateTextParser.isCoordinateOnlyText("101 Restaurant")).isFalse();
        assertThat(CoordinateTextParser.isCoordinateOnlyText("Marktplein Hilversum")).isFalse();
        assertThat(CoordinateTextParser.isCoordinateOnlyText("0.0, 0.0")).isFalse();
        assertThat(CoordinateTextParser.isCoordinateOnlyText("90.1, 10.0")).isFalse();
        assertThat(CoordinateTextParser.isCoordinateOnlyText(null)).isFalse();
        assertThat(CoordinateTextParser.isCoordinateOnlyText("   ")).isFalse();
    }

    private static void assertParses(String title, double expectedLat, double expectedLng) {
        Optional<GeoPoint> parsed = CoordinateTextParser.parse(title);
        assertThat(parsed).as(title).isPresent();
        assertThat(parsed.get().latitude()).isCloseTo(expectedLat, within(TOLERANCE));
        assertThat(parsed.get().longitude()).isCloseTo(expectedLng, within(TOLERANCE));
    }
}
