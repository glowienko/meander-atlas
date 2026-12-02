package com.meanderatlas.atlas.domain.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class AtlasStatsEarthCoverageTest {

    @Test
    void reportsEarthLandAreaExcludingAntarcticaAsASingleConstant() {
        assertThat(AtlasStats.EarthLandCoverage.EARTH_LAND_AREA_KM2_EXCLUDING_ANTARCTICA)
                .isEqualTo(148_940_000.0);
    }

    @Test
    void computesCountryAndAdmin1RatiosIndependently() {
        AtlasStats.EarthLandCoverage coverage =
                new AtlasStats.EarthLandCoverage(1_227_877.192, 307_541.814);

        assertThat(coverage.countryVisitedRatio()).isCloseTo(0.008244106, within(0.000000001));
        assertThat(coverage.admin1VisitedRatio()).isCloseTo(0.002064871, within(0.000000001));
        assertThat(coverage.countryVisitedRatio()).isGreaterThan(coverage.admin1VisitedRatio());
    }

    @Test
    void clampsRatiosToZeroAndOne() {
        AtlasStats.EarthLandCoverage coverage =
                new AtlasStats.EarthLandCoverage(
                        -1.0,
                        AtlasStats.EarthLandCoverage.EARTH_LAND_AREA_KM2_EXCLUDING_ANTARCTICA
                                * 2.0);

        assertThat(coverage.countryVisitedRatio()).isZero();
        assertThat(coverage.admin1VisitedRatio()).isEqualTo(1.0);
    }
}
