package com.meanderatlas.ingestion.domain.enrichment;

import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.ingestion.domain.enrichment.OsmTagCategoryMapper.OsmCategoryMapping;
import com.meanderatlas.shared.PlaceCategory;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public final class GeoapifyCategoryMapper {

    public static final String CATEGORIES_TAG = "geoapify:categories";

    private static final Map<String, PlaceCategory> BY_GROUP =
            Map.ofEntries(
                    Map.entry("catering", PlaceCategory.RESTAURANT),
                    Map.entry("catering.cafe", PlaceCategory.CAFE_BAR),
                    Map.entry("catering.bar", PlaceCategory.CAFE_BAR),
                    Map.entry("catering.pub", PlaceCategory.CAFE_BAR),
                    Map.entry("catering.ice_cream", PlaceCategory.CAFE_BAR),
                    Map.entry("accommodation", PlaceCategory.HOTEL),
                    Map.entry("entertainment.museum", PlaceCategory.MUSEUM),
                    Map.entry("tourism.sights", PlaceCategory.LANDMARK),
                    Map.entry("tourism.attraction", PlaceCategory.LANDMARK),
                    Map.entry("religion", PlaceCategory.SACRAL),
                    Map.entry("natural.mountain", PlaceCategory.MOUNTAIN),
                    Map.entry("natural.water", PlaceCategory.WATER),
                    Map.entry("national_park", PlaceCategory.NATURE_PARK),
                    Map.entry("tourism.viewpoint", PlaceCategory.VIEWPOINT),
                    Map.entry("commercial.supermarket", PlaceCategory.GROCERIES),
                    Map.entry("commercial.food_and_drink", PlaceCategory.GROCERIES),
                    Map.entry("healthcare.pharmacy", PlaceCategory.PHARMACY),
                    Map.entry("parking", PlaceCategory.PARKING),
                    Map.entry("public_transport", PlaceCategory.TRANSPORT),
                    Map.entry("commercial", PlaceCategory.SHOPPING));

    private GeoapifyCategoryMapper() {}

    public static PlaceCategory categoryOf(List<String> categories) {
        return primaryCategory(categories)
                .map(GeoapifyCategoryMapper::categoryFor)
                .orElse(PlaceCategory.UNCATEGORIZED);
    }

    public static Optional<OsmCategoryMapping> mappingOf(Map<String, String> tags) {
        String joined = TextNormalizer.trimToNull(tags.get(CATEGORIES_TAG));
        if (joined == null) {
            return Optional.empty();
        }
        List<String> categories = split(joined);
        return primaryCategory(categories)
                .map(primary -> new OsmCategoryMapping(categoryOf(categories), primary));
    }

    private static List<String> split(String joined) {
        return Arrays.stream(joined.split(","))
                .map(TextNormalizer::trimToNull)
                .filter(Objects::nonNull)
                .toList();
    }

    private static Optional<String> primaryCategory(List<String> categories) {
        return categories.stream()
                .map(TextNormalizer::trimToNull)
                .filter(Objects::nonNull)
                .filter(category -> knownPrefix(category).isPresent())
                .findFirst();
    }

    private static PlaceCategory categoryFor(String category) {
        return knownPrefix(category)
                .flatMap(prefix -> Optional.ofNullable(BY_GROUP.get(prefix)))
                .orElse(PlaceCategory.UNCATEGORIZED);
    }

    private static Optional<String> knownPrefix(String category) {
        return Stream.concat(Stream.of(category), shorterPrefixes(category))
                .filter(BY_GROUP::containsKey)
                .findFirst();
    }

    private static Stream<String> shorterPrefixes(String category) {
        return IntStream.iterate(
                        category.lastIndexOf('.'),
                        dot -> dot > 0,
                        dot -> category.lastIndexOf('.', dot - 1))
                .mapToObj(dot -> category.substring(0, dot));
    }
}
