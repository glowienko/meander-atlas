import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { RegionDossierView } from "../../../api/client";
import { SAMPLE_PLACE } from "../../../test/atlasFixtures";
import { RegionDossierDrawer } from "./RegionDossierDrawer";

describe("RegionDossierDrawer", () => {
  it("renders the completion ring, country flag, filter notice, and bulk visit action", () => {
    const onOpenBulkVisit = vi.fn();
    const onClearFilters = vi.fn();
    const dossier: RegionDossierView = {
      region: {
        id: "33333333-3333-3333-3333-333333333333",
        level: "COUNTRY",
        code: "PL",
        countryCode: "PL",
        name: "Poland",
        totalPlaces: 2,
        visitedPlaces: 1,
        unvisitedPlaces: 1,
        needsTriagePlaces: 0,
        completionRatio: 0.5,
        minLng: 14,
        minLat: 49,
        maxLng: 24,
        maxLat: 55,
      },
      childRegions: [
        {
          id: "55555555-5555-5555-5555-555555555555",
          level: "ADMIN1",
          code: "PL-12",
          countryCode: "PL",
          name: "Małopolskie",
          totalPlaces: 2,
          visitedPlaces: 1,
          unvisitedPlaces: 1,
          needsTriagePlaces: 0,
          completionRatio: 0.5,
          minLng: 19,
          minLat: 49,
          maxLng: 20,
          maxLat: 50,
        },
      ],
      places: [SAMPLE_PLACE],
    };

    render(
      <RegionDossierDrawer
        dossier={dossier}
        isLoading={false}
        isError={false}
        isMutating={false}
        activeFilterCount={1}
        onClearFilters={onClearFilters}
        onClose={vi.fn()}
        onSelectRegion={vi.fn()}
        onSelectPlace={vi.fn()}
        onToggleVisitStatus={vi.fn()}
        onOpenBulkVisit={onOpenBulkVisit}
        onResetView={vi.fn()}
      />,
    );

    expect(screen.getByTestId("region-completion-ring")).toHaveTextContent("50%");
    const dossierFlag = screen.getByTestId("dossier-country-flag");
    const dossierFlagIcon = dossierFlag.querySelector(".fi-pl");
    expect(dossierFlagIcon).not.toBeNull();
    expect(dossierFlagIcon).toHaveAttribute("aria-hidden", "true");
    expect(screen.getByRole("button", { name: /Małopolskie/ }).querySelector(".fi-pl")).toBeNull();
    expect(screen.getByText("1 of 2 visited (50%)")).toBeInTheDocument();
    expect(screen.getByText("Select region (1)")).toBeInTheDocument();
    expect(screen.getByTestId("dossier-filter-notice")).toHaveTextContent(
      "Map filter active (1 pin shown)",
    );
    fireEvent.click(screen.getByRole("button", { name: "Show all" }));
    expect(onClearFilters).toHaveBeenCalledTimes(1);
    fireEvent.click(screen.getByTestId("dossier-bulk-visit-button"));
    expect(onOpenBulkVisit).toHaveBeenCalledWith([SAMPLE_PLACE], "Mark Poland places visited");
  });
});
