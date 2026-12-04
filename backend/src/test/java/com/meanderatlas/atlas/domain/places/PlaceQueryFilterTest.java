package com.meanderatlas.atlas.domain.places;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meanderatlas.shared.PlaceCategory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlaceQueryFilterTest {

    @Test
    void normalizesCategoriesAndListsIntoImmutableSortedSelections() {
        List<PlaceCategory> mutableCategories =
                new ArrayList<>(List.of(PlaceCategory.RESTAURANT, PlaceCategory.LANDMARK));

        PlaceQueryFilter filter =
                new PlaceQueryFilter(
                        "  krakow  ",
                        null,
                        null,
                        mutableCategories,
                        " personal ",
                        Arrays.asList("Ulubione", "  Starred  ", "Ulubione", "   "),
                        " pl ",
                        null,
                        null);

        assertThat(filter.q()).isEqualTo("krakow");
        assertThat(filter.account()).isEqualTo("personal");
        assertThat(filter.countryCode()).isEqualTo("PL");
        assertThat(filter.categories())
                .containsExactly(PlaceCategory.RESTAURANT, PlaceCategory.LANDMARK);
        assertThat(filter.lists()).containsExactly("Starred", "Ulubione");
        assertThatThrownBy(() -> filter.categories().add(PlaceCategory.HOTEL))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> filter.lists().add("Wishlist"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void treatsAnEmptySelectionAsNoFilter() {
        PlaceQueryFilter filter =
                new PlaceQueryFilter(
                        null, null, null, List.of(), null, List.of(), null, null, null);

        assertThat(filter.categories()).isEmpty();
        assertThat(filter.lists()).isEmpty();
        assertThat(PlaceQueryFilter.forCountry("PL").categories()).isEmpty();
        assertThat(PlaceQueryFilter.forCountry("PL").lists()).isEmpty();
        assertThat(PlaceQueryFilter.forAdmin1(UUID.randomUUID()).lists()).isEmpty();
    }

    @Test
    void duplicatesAndNullElementsCollapseDeterministically() {
        PlaceQueryFilter filter =
                new PlaceQueryFilter(
                        null,
                        null,
                        null,
                        Arrays.asList(PlaceCategory.SACRAL, null, PlaceCategory.SACRAL),
                        null,
                        Arrays.asList(null, "Starred", "Starred"),
                        null,
                        null,
                        null);

        assertThat(filter.categories()).containsExactly(PlaceCategory.SACRAL);
        assertThat(filter.lists()).containsExactly("Starred");
    }
}
