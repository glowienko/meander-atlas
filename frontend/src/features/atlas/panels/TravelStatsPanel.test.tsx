import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { AtlasStatsView } from "../../../api/client";
import { TravelStatsPanel } from "./TravelStatsPanel";

describe("TravelStatsPanel", () => {
  it("renders land coverage, country flags, category filters, and country selection", () => {
    const onFilterCategory = vi.fn();
    const onSelectCountry = vi.fn();
    const stats: AtlasStatsView = {
      totalMappedPlaces: 12,
      visitedPlaces: 5,
      unvisitedPlaces: 6,
      needsTriagePlaces: 1,
      visitedCountries: 2,
      totalSavedCountries: 4,
      visitedAdmin1Regions: 3,
      totalSavedAdmin1Regions: 7,
      countries: [
        { countryCode: "PL", countryName: "Poland", totalPlaces: 3, visitedPlaces: 2 },
        { countryCode: "JP", countryName: "Japan", totalPlaces: 1, visitedPlaces: 0 },
      ],
      earthLandCoverage: {
        countryVisitedAreaKm2: 1_221_288,
        admin1VisitedAreaKm2: 312_774,
        earthLandAreaKm2: 148_940_000,
        countryVisitedRatio: 0.0082,
        admin1VisitedRatio: 0.0021,
      },
      categories: [{ category: "MOUNTAIN", totalCount: 4, visitedCount: 2 }],
      topSubcategories: [
        { subcategory: "peak", category: "MOUNTAIN", totalCount: 4, visitedCount: 2 },
      ],
      lists: [
        {
          listName: "Starred",
          listKind: "STARRED",
          placeCount: 12,
          hidden: false,
        },
      ],
    };

    render(
      <TravelStatsPanel
        stats={stats}
        isLoading={false}
        isError={false}
        onClose={vi.fn()}
        onFilterCategory={onFilterCategory}
        onSelectCountry={onSelectCountry}
      />,
    );

    expect(screen.getByTestId("earth-land-visited")).toHaveTextContent("Earth's land visited");
    expect(screen.getByTestId("earth-land-visited")).toHaveTextContent("0.82%");
    expect(screen.getByTestId("earth-land-visited")).toHaveTextContent("148.94M km²");
    expect(screen.getByTestId("earth-land-visited")).toHaveTextContent("0.21% by region");
    expect(
      within(screen.getByTestId("country-flag-row")).getByTestId("continent-group-Europe"),
    ).toBeVisible();
    expect(
      within(screen.getByTestId("country-flag-row")).getByTestId("continent-group-Asia"),
    ).toBeVisible();
    const polandFlag = within(screen.getByTestId("country-flag-row")).getByTestId(
      "country-flag-PL",
    );
    expect(polandFlag).toBeVisible();
    fireEvent.click(polandFlag);
    expect(onSelectCountry).toHaveBeenCalledWith("PL");
    expect(
      within(screen.getByTestId("country-flag-row")).getByTestId("country-flag-JP"),
    ).toBeVisible();
    expect(screen.getByText("Regions visited")).toBeInTheDocument();
    expect(screen.queryByText(/Admin-1/)).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Mountains & Peaks/i }));
    expect(onFilterCategory).toHaveBeenCalledWith(["MOUNTAIN"]);
  });
});
