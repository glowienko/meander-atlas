package com.meanderatlas.atlas.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meanderatlas.atlas.domain.RegionLevel;
import com.meanderatlas.atlas.domain.boundaries.BoundaryFeature;
import com.meanderatlas.atlas.domain.boundaries.RegionBoundaryRepository;
import com.meanderatlas.atlas.domain.stats.AtlasStats;
import com.meanderatlas.atlas.domain.stats.AtlasStatsRepository;
import com.meanderatlas.atlas.domain.stats.RegionSummary;
import com.meanderatlas.atlas.domain.stats.RegionSummaryFilter;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class QueryAtlasRegionsTileTest {

    private static final UserId USER_ID = new UserId(UUID.randomUUID());

    @Test
    void validatesTileCoordinatesAndNormalizesScopeAndCountryCode() {
        CapturingBoundaryRepository repo = new CapturingBoundaryRepository();
        QueryAtlasRegions useCase =
                new QueryAtlasRegions(
                        new EmptyStatsRepository(),
                        new FakePlaceRepository(new InMemoryAtlasStore()),
                        repo,
                        () -> USER_ID);

        byte[] world = useCase.mvtTile(RegionLevel.COUNTRY, 0, 0, 0, "   ");
        assertThat(world).containsExactly(1, 2);
        assertThat(repo.lastLevel).isEqualTo(RegionLevel.COUNTRY);
        assertThat(repo.lastCountryCode).isNull();

        useCase.mvtTile(RegionLevel.ADMIN1, 4, 8, 5, " fr ");
        assertThat(repo.lastLevel).isEqualTo(RegionLevel.ADMIN1);
        assertThat(repo.lastCountryCode).isEqualTo("FR");

        useCase.mvtTile(RegionLevel.ADMIN1, 14, 16383, 16383, null);
        assertThat(repo.lastZ).isEqualTo(14);
        assertThat(repo.lastCountryCode).isNull();

        assertThatThrownBy(() -> useCase.mvtTile(RegionLevel.COUNTRY, -1, 0, 0, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> useCase.mvtTile(RegionLevel.COUNTRY, 15, 0, 0, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> useCase.mvtTile(RegionLevel.COUNTRY, 0, 1, 0, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> useCase.mvtTile(RegionLevel.COUNTRY, 1, -1, 0, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> useCase.mvtTile(RegionLevel.COUNTRY, 1, 0, 2, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> useCase.mvtTile(RegionLevel.CITY, 0, 0, 0, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static final class EmptyStatsRepository implements AtlasStatsRepository {

        @Override
        public List<RegionSummary> findRegionSummaries(
                UserId userId,
                RegionLevel level,
                @Nullable String countryCode,
                RegionSummaryFilter filter) {
            return List.of();
        }

        @Override
        public Optional<RegionSummary> findRegionSummary(
                UserId userId, RegionLevel level, String code) {
            return Optional.empty();
        }

        @Override
        public AtlasStats fetchStats(UserId userId) {
            throw new UnsupportedOperationException("stats not used by tile queries");
        }
    }

    private static final class CapturingBoundaryRepository implements RegionBoundaryRepository {

        private @Nullable RegionLevel lastLevel;
        private int lastZ;
        private @Nullable String lastCountryCode;

        @Override
        public int upsertBoundaries(List<BoundaryFeature> features, double simplifyTolerance) {
            return 0;
        }

        @Override
        public long countByLevel(RegionLevel level) {
            return 0;
        }

        @Override
        public int assignRegionsToUntaggedPlaces() {
            return 0;
        }

        @Override
        public byte[] fetchRegionMvtTile(
                RegionLevel level, int z, int x, int y, @Nullable String countryCode) {
            this.lastLevel = level;
            this.lastZ = z;
            this.lastCountryCode = countryCode;
            return new byte[] {1, 2};
        }
    }
}
