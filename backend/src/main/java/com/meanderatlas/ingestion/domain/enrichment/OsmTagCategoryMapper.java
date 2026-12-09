package com.meanderatlas.ingestion.domain.enrichment;

import com.meanderatlas.shared.PlaceCategory;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public final class OsmTagCategoryMapper {

    private static final Set<String> HOTEL_TOURISM =
            Set.of(
                    "hotel",
                    "hostel",
                    "motel",
                    "guest_house",
                    "chalet",
                    "alpine_hut",
                    "wilderness_hut",
                    "camp_site",
                    "caravan_site",
                    "apartment",
                    "resort");
    private static final Set<String> RESTAURANT_AMENITY =
            Set.of("restaurant", "fast_food", "food_court");
    private static final Set<String> CAFE_BAR_AMENITY =
            Set.of("cafe", "bar", "pub", "ice_cream", "coffee_shop", "biergarten", "nightclub");
    private static final Set<String> LANDMARK_AMENITY =
            Set.of("theatre", "arts_centre", "cinema", "opera_house", "marketplace", "fountain");
    private static final Set<String> PHARMACY_AMENITY =
            Set.of("pharmacy", "clinic", "hospital", "doctors");
    private static final Set<String> PARKING_AMENITY =
            Set.of("parking", "parking_entrance", "bicycle_parking", "parking_space");
    private static final Set<String> TRANSPORT_AMENITY =
            Set.of("bus_station", "ferry_terminal", "taxi");
    private static final Set<String> SACRAL_HISTORIC =
            Set.of(
                    "church",
                    "chapel",
                    "cathedral",
                    "monastery",
                    "mosque",
                    "synagogue",
                    "temple",
                    "shrine",
                    "wayside_shrine");
    private static final Set<String> LANDMARK_HISTORIC =
            Set.of(
                    "castle",
                    "palace",
                    "fort",
                    "fortress",
                    "citadel",
                    "ruins",
                    "monument",
                    "memorial",
                    "archaeological_site",
                    "manor",
                    "city_gate",
                    "tower",
                    "lighthouse",
                    "bridge");
    private static final Set<String> MOUNTAIN_NATURAL =
            Set.of(
                    "peak",
                    "volcano",
                    "saddle",
                    "ridge",
                    "cliff",
                    "cave_entrance",
                    "glacier",
                    "valley",
                    "gorge",
                    "canyon");
    private static final Set<String> WATER_NATURAL =
            Set.of(
                    "water",
                    "lake",
                    "lagoon",
                    "waterfall",
                    "hot_spring",
                    "geyser",
                    "spring",
                    "beach",
                    "bay",
                    "fjord",
                    "cape",
                    "island");
    private static final Set<String> NATURE_PARK_NATURAL =
            Set.of("wood", "forest", "national_park", "heath", "wetland");
    private static final Set<String> WATER_WATERWAY =
            Set.of("waterfall", "river", "canal", "rapids");
    private static final Set<String> NATURE_PARK_LEISURE =
            Set.of("park", "garden", "nature_reserve", "botanical_garden", "arboretum");
    private static final Set<String> WATER_LEISURE =
            Set.of("marina", "swimming_area", "beach_resort");
    private static final Set<String> ATTRACTION_TOURISM =
            Set.of("attraction", "artwork", "theme_park", "zoo", "aquarium");
    private static final Set<String> CAFE_BAR_CRAFT =
            Set.of("brewery", "winery", "distillery", "bakery");
    private static final Set<String> CAFE_BAR_SHOP =
            Set.of(
                    "bakery",
                    "pastry",
                    "confectionery",
                    "coffee",
                    "tea",
                    "wine",
                    "ice_cream",
                    "chocolate",
                    "deli");
    private static final Set<String> RESTAURANT_SHOP = Set.of("seafood", "cheese");
    private static final Set<String> GROCERIES_SHOP =
            Set.of("supermarket", "convenience", "greengrocer", "grocery", "butcher", "farm");
    private static final Set<String> SHOPPING_SHOP =
            Set.of(
                    "mall",
                    "department_store",
                    "clothes",
                    "outdoor",
                    "sports",
                    "books",
                    "antiques",
                    "gift",
                    "souvenir",
                    "electronics",
                    "shoes",
                    "hardware",
                    "variety_store",
                    "general");
    private static final Set<String> TRANSPORT_RAILWAY =
            Set.of("station", "halt", "tram_stop", "subway_entrance");
    private static final Set<String> TRANSPORT_PUBLIC =
            Set.of("station", "stop_position", "platform");
    private static final Set<String> TRANSPORT_AEROWAY = Set.of("aerodrome", "terminal");
    private static final Set<String> LANDMARK_MAN_MADE =
            Set.of("lighthouse", "tower", "observation_tower", "bridge", "pier", "windmill");
    private static final Set<String> LANDMARK_BUILDING =
            Set.of("castle", "palace", "civic", "townhall");
    private static final Set<String> AERIALWAY_STATION = Set.of("station");
    private static final Set<String> VIEWPOINT_TOURISM = Set.of("viewpoint");
    private static final Set<String> MUSEUM_TOURISM = Set.of("museum", "gallery");
    private static final Set<String> SACRAL_AMENITY = Set.of("place_of_worship", "monastery");
    private static final Set<String> MUSEUM_AMENITY = Set.of("planetarium");
    private static final Set<String> RESTROOM_AMENITY = Set.of("toilets");
    private static final Set<String> STADIUM_LEISURE = Set.of("stadium");
    private static final Set<String> PROTECTED_BOUNDARY = Set.of("national_park", "protected_area");
    private static final Set<String> MUSEUM_BUILDING = Set.of("museum");
    private static final Set<String> HOTEL_BUILDING = Set.of("hotel");
    private static final Set<String> TRANSPORT_BUILDING = Set.of("train_station");
    private static final List<TagRule> RULES =
            List.of(
                    valueRule("tourism", VIEWPOINT_TOURISM, PlaceCategory.VIEWPOINT),
                    valueRule("tourism", MUSEUM_TOURISM, PlaceCategory.MUSEUM),
                    valueRule("tourism", HOTEL_TOURISM, PlaceCategory.HOTEL),
                    valueRule("amenity", RESTAURANT_AMENITY, PlaceCategory.RESTAURANT, "cuisine"),
                    valueRule("amenity", CAFE_BAR_AMENITY, PlaceCategory.CAFE_BAR),
                    valueRule("amenity", SACRAL_AMENITY, PlaceCategory.SACRAL, "religion"),
                    valueRule("amenity", LANDMARK_AMENITY, PlaceCategory.LANDMARK),
                    valueRule("amenity", MUSEUM_AMENITY, PlaceCategory.MUSEUM),
                    valueRule("amenity", PHARMACY_AMENITY, PlaceCategory.PHARMACY),
                    valueRule("amenity", RESTROOM_AMENITY, PlaceCategory.RESTROOM),
                    valueRule("amenity", PARKING_AMENITY, PlaceCategory.PARKING),
                    valueRule("amenity", TRANSPORT_AMENITY, PlaceCategory.TRANSPORT),
                    OsmTagCategoryMapper::archaeologicalSite,
                    valueRule("historic", SACRAL_HISTORIC, PlaceCategory.SACRAL),
                    valueRule("historic", LANDMARK_HISTORIC, PlaceCategory.LANDMARK),
                    OsmTagCategoryMapper::heritageAttraction,
                    valueRule("natural", MOUNTAIN_NATURAL, PlaceCategory.MOUNTAIN),
                    valueRule("natural", WATER_NATURAL, PlaceCategory.WATER),
                    valueRule("natural", NATURE_PARK_NATURAL, PlaceCategory.NATURE_PARK),
                    valueRule("waterway", WATER_WATERWAY, PlaceCategory.WATER),
                    valueRule("leisure", NATURE_PARK_LEISURE, PlaceCategory.NATURE_PARK),
                    valueRule("leisure", WATER_LEISURE, PlaceCategory.WATER),
                    valueRule("leisure", STADIUM_LEISURE, PlaceCategory.LANDMARK),
                    valueRule("boundary", PROTECTED_BOUNDARY, PlaceCategory.NATURE_PARK),
                    valueRule("tourism", ATTRACTION_TOURISM, PlaceCategory.LANDMARK),
                    valueRule("craft", CAFE_BAR_CRAFT, PlaceCategory.CAFE_BAR),
                    valueRule("shop", GROCERIES_SHOP, PlaceCategory.GROCERIES),
                    valueRule("shop", CAFE_BAR_SHOP, PlaceCategory.CAFE_BAR),
                    valueRule("shop", RESTAURANT_SHOP, PlaceCategory.RESTAURANT),
                    valueRule("shop", SHOPPING_SHOP, PlaceCategory.SHOPPING),
                    valueRule("man_made", LANDMARK_MAN_MADE, PlaceCategory.LANDMARK),
                    valueRule("railway", TRANSPORT_RAILWAY, PlaceCategory.TRANSPORT),
                    valueRule("public_transport", TRANSPORT_PUBLIC, PlaceCategory.TRANSPORT),
                    valueRule("aeroway", TRANSPORT_AEROWAY, PlaceCategory.TRANSPORT),
                    fixedSubcategoryRule(
                            "aerialway", AERIALWAY_STATION, PlaceCategory.TRANSPORT, "cable_car"),
                    valueRule("building", SACRAL_HISTORIC, PlaceCategory.SACRAL),
                    valueRule("building", LANDMARK_BUILDING, PlaceCategory.LANDMARK),
                    valueRule("building", MUSEUM_BUILDING, PlaceCategory.MUSEUM),
                    valueRule("building", HOTEL_BUILDING, PlaceCategory.HOTEL),
                    valueRule("building", TRANSPORT_BUILDING, PlaceCategory.TRANSPORT));

    private OsmTagCategoryMapper() {}

    public static OsmCategoryMapping map(Map<String, String> tags) {
        if (tags.isEmpty()) {
            return OsmCategoryMapping.UNCATEGORIZED;
        }
        return RULES.stream()
                .map(rule -> rule.resolve(tags))
                .flatMap(Optional::stream)
                .findFirst()
                .orElse(OsmCategoryMapping.UNCATEGORIZED);
    }

    public static boolean isNatureParkLeisure(String value) {
        return NATURE_PARK_LEISURE.contains(value);
    }

    public static boolean isProtectedArea(@Nullable String value) {
        return "national_park".equals(value) || "protected_area".equals(value);
    }

    private static TagRule valueRule(String tag, Set<String> values, PlaceCategory category) {
        return valueRule(tag, values, category, null);
    }

    private static TagRule valueRule(
            String tag,
            Set<String> values,
            PlaceCategory category,
            @Nullable String subcategoryTag) {
        return tags -> {
            String value = normalizeValue(tags.get(tag));
            if (value == null || !values.contains(value)) {
                return Optional.empty();
            }
            String override =
                    subcategoryTag == null ? null : normalizeValue(tags.get(subcategoryTag));
            return Optional.of(
                    new OsmCategoryMapping(category, override == null ? value : override));
        };
    }

    private static TagRule fixedSubcategoryRule(
            String tag, Set<String> values, PlaceCategory category, String subcategory) {
        return tags -> {
            String value = normalizeValue(tags.get(tag));
            return value != null && values.contains(value)
                    ? Optional.of(new OsmCategoryMapping(category, subcategory))
                    : Optional.empty();
        };
    }

    private static Optional<OsmCategoryMapping> archaeologicalSite(Map<String, String> tags) {
        String historic = normalizeValue(tags.get("historic"));
        boolean archaeological =
                "archaeological".equals(normalizeValue(tags.get("site_type")))
                        || "archaeological_site".equals(historic)
                        || normalizeValue(tags.get("archaeological_site")) != null
                        || "ruins".equals(historic)
                        || "yes".equals(normalizeValue(tags.get("ruins")));
        return archaeological
                ? Optional.of(new OsmCategoryMapping(PlaceCategory.LANDMARK, "archaeological_site"))
                : Optional.empty();
    }

    private static Optional<OsmCategoryMapping> heritageAttraction(Map<String, String> tags) {
        boolean attraction = "attraction".equals(normalizeValue(tags.get("tourism")));
        boolean heritage =
                normalizeValue(tags.get("heritage")) != null
                        || normalizeValue(tags.get("historic")) != null;
        return attraction && heritage
                ? Optional.of(new OsmCategoryMapping(PlaceCategory.LANDMARK, "attraction"))
                : Optional.empty();
    }

    private static @Nullable String normalizeValue(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        int semicolon = trimmed.indexOf(';');
        int comma = trimmed.indexOf(',');
        int end = trimmed.length();
        if (semicolon >= 0) {
            end = Math.min(end, semicolon);
        }
        if (comma >= 0) {
            end = Math.min(end, comma);
        }
        String first =
                trimmed.substring(0, end)
                        .trim()
                        .toLowerCase(Locale.ROOT)
                        .replace(' ', '_')
                        .replace('-', '_');
        return first.isEmpty() ? null : first;
    }

    @FunctionalInterface
    private interface TagRule {
        Optional<OsmCategoryMapping> resolve(Map<String, String> tags);
    }

    public record OsmCategoryMapping(PlaceCategory category, @Nullable String subcategory) {
        public static final OsmCategoryMapping UNCATEGORIZED =
                new OsmCategoryMapping(PlaceCategory.UNCATEGORIZED, null);
    }
}
