package com.meanderatlas.ingestion.domain.enrichment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.OpenPoiCandidate;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.OpenPoiMatch;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.UnanchoredLookupTarget;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.GeoDistance;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OpenPoiMatcherTest {

    @Test
    void matchesPolishFoldedAndBilingualNamesWithinExactAnchorRadius() {
        PlaceEnrichmentTargetView target =
                new PlaceEnrichmentTargetView(
                        PlaceId.random(),
                        "Pałac Łazienkowski",
                        new GeoPoint(52.2151, 21.0358),
                        CoordSource.TAKEOUT,
                        PlaceCategory.UNCATEGORIZED,
                        CategorySource.HEURISTIC,
                        null,
                        null,
                        "PL",
                        null);
        OpenPoiCandidate candidate =
                new OpenPoiCandidate(
                        "way/101",
                        "Palac Lazienkowski",
                        new GeoPoint(52.2153, 21.0360),
                        Map.of(
                                "tourism",
                                "museum",
                                "name",
                                "Pałac na Wyspie",
                                "name:en",
                                "Palac Lazienkowski"),
                        "Warszawa",
                        "PL",
                        "Tu-Su 10:00-18:00");

        Optional<OpenPoiMatch> match = OpenPoiMatcher.matchAnchored(target, List.of(candidate));

        assertThat(match).isPresent();
        assertThat(match.get().category()).isEqualTo(PlaceCategory.MUSEUM);
        assertThat(match.get().cityName()).isEqualTo("Warszawa");
        assertThat(match.get().openingHoursRaw()).isEqualTo("Tu-Su 10:00-18:00");
        assertThat(match.get().score()).isGreaterThan(0.90);
    }

    @Test
    void derivesCategoryFromGeoapifyCategoriesWhenTheCandidateCarriesThem() {
        PlaceEnrichmentTargetView target =
                new PlaceEnrichmentTargetView(
                        PlaceId.random(),
                        "Wawel Royal Castle",
                        new GeoPoint(50.0540, 19.9354),
                        CoordSource.TAKEOUT,
                        PlaceCategory.UNCATEGORIZED,
                        CategorySource.HEURISTIC,
                        null,
                        null,
                        "PL",
                        null);
        OpenPoiCandidate candidate =
                new OpenPoiCandidate(
                        null,
                        "Wawel Royal Castle",
                        new GeoPoint(50.0541, 19.9355),
                        Map.of(GeoapifyCategoryMapper.CATEGORIES_TAG, "tourism.attraction"),
                        "Kraków",
                        "PL",
                        "Mo-Su 09:00-17:00");

        Optional<OpenPoiMatch> match = OpenPoiMatcher.matchAnchored(target, List.of(candidate));

        assertThat(match)
                .hasValueSatisfying(matched -> {
                    assertThat(matched.category()).isEqualTo(PlaceCategory.LANDMARK);
                    assertThat(matched.subcategory()).isEqualTo("tourism.attraction");
                    assertThat(matched.cityName()).isEqualTo("Kraków");
                });
    }

    @Test
    void rejectsDistantOrLowNameSimilarityCandidatesOnExactAndApproxAnchors() {
        PlaceEnrichmentTargetView exactTarget =
                new PlaceEnrichmentTargetView(
                        PlaceId.random(),
                        "Wawel Royal Castle",
                        new GeoPoint(50.0540, 19.9354),
                        CoordSource.TAKEOUT,
                        PlaceCategory.UNCATEGORIZED,
                        CategorySource.HEURISTIC,
                        null,
                        null,
                        "PL",
                        null);
        OpenPoiCandidate tooFarExact =
                new OpenPoiCandidate(
                        "way/201",
                        "Wawel Royal Castle",
                        new GeoPoint(50.0620, 19.9354),
                        Map.of("historic", "castle"),
                        "Krakow",
                        "PL",
                        null);
        OpenPoiCandidate wrongNameNear =
                new OpenPoiCandidate(
                        "node/202",
                        "Biedronka Supermarket",
                        new GeoPoint(50.0541, 19.9355),
                        Map.of("shop", "supermarket"),
                        "Krakow",
                        "PL",
                        null);

        assertThat(OpenPoiMatcher.matchAnchored(exactTarget, List.of(tooFarExact, wrongNameNear)))
                .isEmpty();

        PlaceEnrichmentTargetView approxTarget =
                new PlaceEnrichmentTargetView(
                        PlaceId.random(),
                        "Miradouro da Senhora do Monte",
                        new GeoPoint(38.7190, -9.1325),
                        CoordSource.TAKEOUT_S2_APPROX,
                        PlaceCategory.VIEWPOINT,
                        CategorySource.HEURISTIC,
                        null,
                        null,
                        "PT",
                        null);
        OpenPoiCandidate withinApproxRadius =
                new OpenPoiCandidate(
                        "node/203",
                        "Miradouro da Senhora do Monte",
                        new GeoPoint(38.7260, -9.1325),
                        Map.of("tourism", "viewpoint"),
                        "Lisboa",
                        "PT",
                        null);

        Optional<OpenPoiMatch> approxMatch =
                OpenPoiMatcher.matchAnchored(approxTarget, List.of(withinApproxRadius));
        assertThat(approxMatch).isPresent();
        assertThat(approxMatch.get().category()).isEqualTo(PlaceCategory.VIEWPOINT);
    }

    @Test
    void enforcesUnanchoredThresholdCountryHintAndAmbiguityGuard() {
        UnanchoredLookupTarget target =
                new UnanchoredLookupTarget(UUID.randomUUID(), "Eiffel Tower", null, "FR");

        OpenPoiCandidate paris =
                new OpenPoiCandidate(
                        "way/301",
                        "Eiffel Tower",
                        new GeoPoint(48.8584, 2.2945),
                        Map.of("tourism", "attraction"),
                        "Paris",
                        "FR",
                        null);
        OpenPoiCandidate wrongCountry =
                new OpenPoiCandidate(
                        "node/302",
                        "Eiffel Tower",
                        new GeoPoint(36.1125, -115.1726),
                        Map.of("tourism", "attraction"),
                        "Las Vegas",
                        "US",
                        null);

        Optional<OpenPoiMatch> matched =
                OpenPoiMatcher.matchUnanchored(target, List.of(wrongCountry, paris));
        assertThat(matched).isPresent();
        assertThat(matched.get().cityName()).isEqualTo("Paris");

        UnanchoredLookupTarget noCountryHint =
                new UnanchoredLookupTarget(UUID.randomUUID(), "Eiffel Tower", null, null);
        assertThat(OpenPoiMatcher.matchUnanchored(noCountryHint, List.of(paris, wrongCountry)))
                .isEmpty();
    }

    @Test
    void rejectsPlaceholdersAndComputesSafeGeoDistance() {
        assertThat(OpenPoiMatcher.isGenericPlaceholder("Dropped Pin")).isTrue();
        assertThat(OpenPoiMatcher.isGenericPlaceholder("Reviewed place")).isTrue();
        assertThat(OpenPoiMatcher.isGenericPlaceholder("47.9201, 106.9055")).isTrue();
        assertThat(OpenPoiMatcher.isGenericPlaceholder("  ")).isTrue();
        assertThat(OpenPoiMatcher.isGenericPlaceholder("Wawel Castle")).isFalse();

        GeoPoint krakow = new GeoPoint(50.0540, 19.9354);
        assertThat(GeoDistance.metersBetween(krakow, krakow)).isCloseTo(0.0, within(1e-9));
        assertThat(
                        GeoDistance.metersBetween(
                                new GeoPoint(50.0540, 19.9354), new GeoPoint(50.0640, 19.9354)))
                .isCloseTo(1112.0, within(20.0));
    }

    @Test
    void matchesLocalizedNamesThroughAnyNameTag() {
        PlaceEnrichmentTargetView target =
                target(
                        "Zamek Królewski na Wawelu",
                        50.0540,
                        19.9354,
                        CoordSource.TAKEOUT,
                        PlaceCategory.LANDMARK,
                        "PL");
        OpenPoiCandidate bilingual =
                new OpenPoiCandidate(
                        "way/401",
                        "Wawel Royal Castle",
                        new GeoPoint(50.0541, 19.9355),
                        Map.of(
                                "historic", "castle",
                                "name", "Wawel Royal Castle",
                                "name:pl", "Zamek Królewski na Wawelu"),
                        "Kraków",
                        "PL",
                        null);
        OpenPoiCandidate unrelated =
                new OpenPoiCandidate(
                        "way/402",
                        "Katedra Wawelska",
                        new GeoPoint(50.0541, 19.9355),
                        Map.of(
                                "historic", "church",
                                "name", "Katedra Wawelska",
                                "name:pl", "Katedra Wawelska"),
                        "Kraków",
                        "PL",
                        null);

        assertThat(OpenPoiMatcher.matchAnchored(target, List.of(bilingual))).isPresent();
        assertThat(OpenPoiMatcher.matchAnchored(target, List.of(unrelated))).isEmpty();
    }

    @Test
    void widensApproximateRadiusForAreaCategoriesOnlyWhenTheCategoryAgrees() {
        PlaceEnrichmentTargetView park =
                target(
                        "Namib-Naukluft National Park",
                        -24.66,
                        15.45,
                        CoordSource.TAKEOUT_S2_APPROX,
                        PlaceCategory.NATURE_PARK,
                        "NA");
        OpenPoiCandidate protectedArea =
                new OpenPoiCandidate(
                        "relation/501",
                        "Namib-Naukluft National Park",
                        new GeoPoint(-24.55, 15.45),
                        Map.of(
                                "boundary",
                                "protected_area",
                                "name",
                                "Namib-Naukluft National Park"),
                        null,
                        "NA",
                        null);
        OpenPoiCandidate sameNameHamlet =
                new OpenPoiCandidate(
                        "node/504",
                        "Namib-Naukluft National Park",
                        new GeoPoint(-24.55, 15.45),
                        Map.of("place", "hamlet", "name", "Namib-Naukluft National Park"),
                        null,
                        "NA",
                        null);
        OpenPoiCandidate nearbySameNameHamlet =
                new OpenPoiCandidate(
                        "node/505",
                        "Namib-Naukluft National Park",
                        new GeoPoint(-24.659, 15.45),
                        Map.of("place", "hamlet", "name", "Namib-Naukluft National Park"),
                        null,
                        "NA",
                        null);
        OpenPoiCandidate nearbyViewpoint =
                new OpenPoiCandidate(
                        "node/506",
                        "Namib-Naukluft National Park",
                        new GeoPoint(-24.659, 15.45),
                        Map.of("tourism", "viewpoint", "name", "Namib-Naukluft National Park"),
                        null,
                        "NA",
                        null);
        OpenPoiCandidate sameNameHotel =
                new OpenPoiCandidate(
                        "way/502",
                        "Namib-Naukluft National Park",
                        new GeoPoint(-24.55, 15.45),
                        Map.of("tourism", "hotel", "name", "Namib-Naukluft National Park"),
                        null,
                        "NA",
                        null);

        OpenPoiCandidate containmentName =
                new OpenPoiCandidate(
                        "relation/503",
                        "Namib-Naukluft",
                        new GeoPoint(-24.55, 15.45),
                        Map.of("boundary", "protected_area", "name", "Namib-Naukluft"),
                        null,
                        "NA",
                        null);

        assertThat(OpenPoiMatcher.matchAnchored(park, List.of(protectedArea))).isPresent();
        assertThat(OpenPoiMatcher.matchAnchored(park, List.of(containmentName))).isPresent();
        assertThat(OpenPoiMatcher.matchAnchored(park, List.of(nearbyViewpoint))).isPresent();
        assertThat(OpenPoiMatcher.matchAnchored(park, List.of(sameNameHotel))).isEmpty();
        assertThat(OpenPoiMatcher.matchAnchored(park, List.of(sameNameHamlet))).isEmpty();
        assertThat(OpenPoiMatcher.matchAnchored(park, List.of(nearbySameNameHamlet))).isEmpty();
        PlaceEnrichmentTargetView exactPark =
                target(
                        "Namib-Naukluft National Park",
                        -24.66,
                        15.45,
                        CoordSource.TAKEOUT,
                        PlaceCategory.NATURE_PARK,
                        "NA");
        assertThat(OpenPoiMatcher.matchAnchored(exactPark, List.of(nearbySameNameHamlet)))
                .isEmpty();
        assertThat(OpenPoiMatcher.matchAnchored(exactPark, List.of(protectedArea))).isEmpty();
    }

    @Test
    void matchesLocalitiesForUncategorizedApproximateTargetsAndRejectsNonLocalities() {
        PlaceEnrichmentTargetView town =
                target(
                        "Malcesine",
                        45.70,
                        10.86,
                        CoordSource.TAKEOUT_S2_APPROX,
                        PlaceCategory.UNCATEGORIZED,
                        "IT");
        OpenPoiCandidate locality =
                new OpenPoiCandidate(
                        "node/601",
                        "Malcesine",
                        new GeoPoint(45.745, 10.86),
                        Map.of("place", "town", "name", "Malcesine"),
                        "Malcesine",
                        "IT",
                        null);
        OpenPoiCandidate restaurantWithSameName =
                new OpenPoiCandidate(
                        "node/602",
                        "Malcesine",
                        new GeoPoint(45.745, 10.86),
                        Map.of("amenity", "restaurant", "name", "Malcesine"),
                        "Malcesine",
                        "IT",
                        null);

        assertThat(OpenPoiMatcher.matchAnchored(town, List.of(locality))).isPresent();
        assertThat(OpenPoiMatcher.matchAnchored(town, List.of(restaurantWithSameName))).isEmpty();
        PlaceEnrichmentTargetView restaurant =
                target(
                        "Malcesine",
                        45.70,
                        10.86,
                        CoordSource.TAKEOUT_S2_APPROX,
                        PlaceCategory.RESTAURANT,
                        "IT");
        assertThat(OpenPoiMatcher.matchAnchored(restaurant, List.of(locality))).isEmpty();
    }

    private static PlaceEnrichmentTargetView target(
            String name,
            double lat,
            double lng,
            CoordSource coordSource,
            PlaceCategory category,
            String countryCode) {
        return new PlaceEnrichmentTargetView(
                PlaceId.random(),
                name,
                new GeoPoint(lat, lng),
                coordSource,
                category,
                CategorySource.HEURISTIC,
                null,
                null,
                countryCode,
                null);
    }

    @Test
    void rejectsAreaCandidatesBeyondTheExactAnchorRadiusEvenWithinTheApproximateRadius() {
        PlaceEnrichmentTargetView target =
                new PlaceEnrichmentTargetView(
                        PlaceId.random(),
                        "Wawel Royal Castle",
                        new GeoPoint(50.0000, 19.0000),
                        CoordSource.TAKEOUT,
                        PlaceCategory.NATURE_PARK,
                        CategorySource.HEURISTIC,
                        null,
                        null,
                        "PL",
                        null);
        OpenPoiCandidate candidate =
                new OpenPoiCandidate(
                        "way/900",
                        "Wawel Royal Castel",
                        new GeoPoint(50.0050, 19.0000),
                        Map.of(),
                        "Krakow",
                        "PL",
                        null);

        assertThat(
                        OpenPoiMatcher.nameSimilarity(
                                OpenPoiMatcher.normalizeTitle("Wawel Royal Castle"),
                                OpenPoiMatcher.normalizeTitle("Wawel Royal Castel")))
                .isBetween(0.72, 0.87);
        assertThat(OpenPoiMatcher.matchAnchored(target, List.of(candidate))).isEmpty();
    }
}
