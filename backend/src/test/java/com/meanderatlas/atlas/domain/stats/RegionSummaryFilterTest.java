package com.meanderatlas.atlas.domain.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meanderatlas.shared.PlaceCategory;
import java.util.List;
import org.junit.jupiter.api.Test;

class RegionSummaryFilterTest {

    @Test
    void normalizesMultiSelectFilters() {
        RegionSummaryFilter filter =
                new RegionSummaryFilter(
                        "  museum ",
                        null,
                        List.of(PlaceCategory.MUSEUM, PlaceCategory.NATURE_PARK),
                        " personal ",
                        List.of(" Ulubione ", "Starred"));

        assertThat(filter.q()).isEqualTo("museum");
        assertThat(filter.account()).isEqualTo("personal");
        assertThat(filter.categories())
                .containsExactly(PlaceCategory.MUSEUM, PlaceCategory.NATURE_PARK);
        assertThat(filter.lists()).containsExactly("Starred", "Ulubione");
        assertThatThrownBy(() -> filter.lists().add("Wishlist"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void emptyFilterCarriesNoCategoryOrListSelection() {
        RegionSummaryFilter filter = RegionSummaryFilter.empty();

        assertThat(filter.categories()).isEmpty();
        assertThat(filter.lists()).isEmpty();
        assertThat(filter.q()).isNull();
        assertThat(filter.account()).isNull();
    }
}
