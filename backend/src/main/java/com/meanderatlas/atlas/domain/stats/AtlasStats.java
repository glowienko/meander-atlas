package com.meanderatlas.atlas.domain.stats;

import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceCategory;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record AtlasStats(
        int totalMappedPlaces,
        int visitedPlaces,
        int unvisitedPlaces,
        int needsTriagePlaces,
        int visitedCountries,
        int totalSavedCountries,
        int visitedAdmin1Regions,
        int totalSavedAdmin1Regions,
        List<CountryCount> countries,
        EarthLandCoverage earthLandCoverage,
        List<CategoryCount> categories,
        List<SubcategoryCount> topSubcategories,
        List<AccountListCount> accountLists) {

    public record CountryCount(
            String countryCode, String countryName, int totalPlaces, int visitedPlaces) {}

    public record EarthLandCoverage(double countryVisitedAreaKm2, double admin1VisitedAreaKm2) {

        public static final double EARTH_LAND_AREA_KM2_EXCLUDING_ANTARCTICA = 148_940_000.0;

        public double countryVisitedRatio() {
            return visitedRatio(countryVisitedAreaKm2);
        }

        public double admin1VisitedRatio() {
            return visitedRatio(admin1VisitedAreaKm2);
        }

        private static double visitedRatio(double visitedAreaKm2) {
            double ratio = visitedAreaKm2 / EARTH_LAND_AREA_KM2_EXCLUDING_ANTARCTICA;
            return Math.clamp(ratio, 0.0, 1.0);
        }
    }

    public record CategoryCount(PlaceCategory category, int totalCount, int visitedCount) {}

    public record SubcategoryCount(
            String subcategory, PlaceCategory category, int totalCount, int visitedCount) {}

    public record AccountListCount(
            String accountLabel,
            String listName,
            ListKind listKind,
            int placeCount,
            @Nullable String colorHex,
            boolean hidden) {}
}
