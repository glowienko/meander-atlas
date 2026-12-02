import type { Map as MapLibreMap } from "maplibre-gl";
import { describe, expect, it, vi } from "vitest";
import { showAdmin1Country } from "./mapLayers";

function fakeMap() {
  const setFilter = vi.fn();
  const setTiles = vi.fn();
  const setLayoutProperty = vi.fn();
  const map = {
    getLayer: vi.fn(() => ({})),
    getSource: vi.fn(() => ({ setTiles })),
    setFilter,
    setLayoutProperty,
  } as unknown as MapLibreMap;
  return { map, setFilter, setTiles, setLayoutProperty };
}

describe("showAdmin1Country", () => {
  it("hides the selected country fill while Admin-1 provinces are visible", () => {
    const { map, setFilter, setTiles, setLayoutProperty } = fakeMap();

    showAdmin1Country(map, "TR");

    expect(setTiles).toHaveBeenCalledWith([
      `${window.location.origin}/api/v1/atlas/tiles/regions/ADMIN1/{z}/{x}/{y}.mvt?countryCode=TR`,
    ]);
    expect(setFilter).toHaveBeenCalledWith("atlas-countries-fill", ["!=", ["get", "code"], "TR"]);
    expect(setLayoutProperty).toHaveBeenCalledWith("atlas-admin1-fill", "visibility", "visible");
    expect(setLayoutProperty).toHaveBeenCalledWith("atlas-admin1-outline", "visibility", "visible");
  });

  it("restores country fill and hides Admin-1 layers on reset", () => {
    const { map, setFilter, setLayoutProperty } = fakeMap();

    showAdmin1Country(map, "");

    expect(setFilter).toHaveBeenCalledWith("atlas-countries-fill", null);
    expect(setLayoutProperty).toHaveBeenCalledWith("atlas-admin1-fill", "visibility", "none");
    expect(setLayoutProperty).toHaveBeenCalledWith("atlas-admin1-outline", "visibility", "none");
  });
});
