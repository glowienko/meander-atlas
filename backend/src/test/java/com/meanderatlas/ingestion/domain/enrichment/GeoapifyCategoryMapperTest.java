package com.meanderatlas.ingestion.domain.enrichment;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.shared.PlaceCategory;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GeoapifyCategoryMapperTest {

    @Test
    void mapsGeoapifyCategoriesToPlaceCategories() {
        assertThat(GeoapifyCategoryMapper.categoryOf(List.of("catering.restaurant.pizza")))
                .isEqualTo(PlaceCategory.RESTAURANT);
        assertThat(GeoapifyCategoryMapper.categoryOf(List.of("accommodation.hotel")))
                .isEqualTo(PlaceCategory.HOTEL);
        assertThat(GeoapifyCategoryMapper.categoryOf(List.of("tourism.sights.castle")))
                .isEqualTo(PlaceCategory.LANDMARK);
        assertThat(GeoapifyCategoryMapper.categoryOf(List.of("unknown.thing")))
                .isEqualTo(PlaceCategory.UNCATEGORIZED);
        assertThat(GeoapifyCategoryMapper.categoryOf(List.of()))
                .isEqualTo(PlaceCategory.UNCATEGORIZED);
    }

    @Test
    void prefersTheLongestKnownPrefixAndSkipsUnknownOrBlankCategories() {
        assertThat(
                        GeoapifyCategoryMapper.categoryOf(
                                List.of(
                                        "unknown.thing",
                                        "commercial.supermarket",
                                        "catering.restaurant")))
                .isEqualTo(PlaceCategory.GROCERIES);
        assertThat(GeoapifyCategoryMapper.categoryOf(List.of("", "   ", "parking.parking")))
                .isEqualTo(PlaceCategory.PARKING);
        assertThat(GeoapifyCategoryMapper.categoryOf(List.of("healthcare.pharmacy")))
                .isEqualTo(PlaceCategory.PHARMACY);
        assertThat(GeoapifyCategoryMapper.categoryOf(List.of("national_park")))
                .isEqualTo(PlaceCategory.NATURE_PARK);
        assertThat(GeoapifyCategoryMapper.categoryOf(List.of("catering.cafe")))
                .isEqualTo(PlaceCategory.CAFE_BAR);
        assertThat(GeoapifyCategoryMapper.categoryOf(List.of("catering.bar.pub")))
                .isEqualTo(PlaceCategory.CAFE_BAR);
    }

    @Test
    void mapsTheJoinedCandidateTagBackToACategoryAndFullDottedSubcategory() {
        assertThat(
                        GeoapifyCategoryMapper.mappingOf(
                                Map.of(
                                        GeoapifyCategoryMapper.CATEGORIES_TAG,
                                        "unknown.thing,tourism.sights.castle")))
                .contains(
                        new OsmTagCategoryMapper.OsmCategoryMapping(
                                PlaceCategory.LANDMARK, "tourism.sights.castle"));
        assertThat(GeoapifyCategoryMapper.mappingOf(Map.of())).isEmpty();
        assertThat(
                        GeoapifyCategoryMapper.mappingOf(
                                Map.of(GeoapifyCategoryMapper.CATEGORIES_TAG, "unknown.thing")))
                .isEmpty();
    }
}
