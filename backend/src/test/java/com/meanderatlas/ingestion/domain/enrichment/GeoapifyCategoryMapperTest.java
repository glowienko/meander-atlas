package com.meanderatlas.ingestion.domain.enrichment;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.ingestion.domain.enrichment.OsmTagCategoryMapper.OsmCategoryMapping;
import com.meanderatlas.shared.PlaceCategory;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GeoapifyCategoryMapperTest {

    @Test
    void mapsGeoapifyCategoriesToPlaceCategories() {
        assertThat(categoryOf("catering.restaurant.pizza")).isEqualTo(PlaceCategory.RESTAURANT);
        assertThat(categoryOf("accommodation.hotel")).isEqualTo(PlaceCategory.HOTEL);
        assertThat(categoryOf("tourism.sights.castle")).isEqualTo(PlaceCategory.LANDMARK);
        assertThat(categoryOf("unknown.thing")).isEqualTo(PlaceCategory.UNCATEGORIZED);
        assertThat(categoryOf()).isEqualTo(PlaceCategory.UNCATEGORIZED);
    }

    @Test
    void prefersTheLongestKnownPrefixAndSkipsUnknownOrBlankCategories() {
        assertThat(categoryOf("unknown.thing", "commercial.supermarket", "catering.restaurant"))
                .isEqualTo(PlaceCategory.GROCERIES);
        assertThat(categoryOf("", "   ", "parking.parking")).isEqualTo(PlaceCategory.PARKING);
        assertThat(categoryOf("healthcare.pharmacy")).isEqualTo(PlaceCategory.PHARMACY);
        assertThat(categoryOf("national_park")).isEqualTo(PlaceCategory.NATURE_PARK);
        assertThat(categoryOf("catering.cafe")).isEqualTo(PlaceCategory.CAFE_BAR);
        assertThat(categoryOf("catering.bar.pub")).isEqualTo(PlaceCategory.CAFE_BAR);
    }

    @Test
    void mapsTheJoinedCandidateTagBackToACategoryAndFullDottedSubcategory() {
        assertThat(
                        GeoapifyCategoryMapper.mappingOf(
                                Map.of(
                                        GeoapifyCategoryMapper.CATEGORIES_TAG,
                                        "unknown.thing,tourism.sights.castle")))
                .contains(new OsmCategoryMapping(PlaceCategory.LANDMARK, "tourism.sights.castle"));
        assertThat(GeoapifyCategoryMapper.mappingOf(Map.of())).isEmpty();
        assertThat(
                        GeoapifyCategoryMapper.mappingOf(
                                Map.of(GeoapifyCategoryMapper.CATEGORIES_TAG, "unknown.thing")))
                .isEmpty();
    }

    private static PlaceCategory categoryOf(String... categories) {
        return GeoapifyCategoryMapper.mappingOf(
                        Map.of(GeoapifyCategoryMapper.CATEGORIES_TAG, String.join(",", categories)))
                .map(OsmCategoryMapping::category)
                .orElse(PlaceCategory.UNCATEGORIZED);
    }
}
