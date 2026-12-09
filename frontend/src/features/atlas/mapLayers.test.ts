import type { Map as MapLibreMap } from "maplibre-gl";
import { describe, expect, it, vi } from "vitest";
import {
  type AtlasMapSyncState,
  CATEGORY_ICON_MIN_ZOOM,
  CLUSTER_COLOR,
  hydrateAtlasStyle,
  setCategoryIconVisibility,
  setFocusedCity,
  shouldShowCategoryIcons,
  showAdmin1Country,
} from "./mapLayers";

function fakeMap() {
  const setFilter = vi.fn();
  const setTiles = vi.fn();
  const setData = vi.fn();
  const setLayoutProperty = vi.fn();
  const map = {
    getLayer: vi.fn(() => ({})),
    getSource: vi.fn(() => ({ setTiles, setData })),
    setFilter,
    setLayoutProperty,
  } as unknown as MapLibreMap;
  return { map, setFilter, setTiles, setData, setLayoutProperty };
}

describe("showAdmin1Country", () => {
  it("hides the selected country fill while region polygons are visible", () => {
    const { map, setFilter, setTiles, setLayoutProperty } = fakeMap();

    showAdmin1Country(map, "TR", true);

    expect(setTiles).toHaveBeenCalledWith([
      `${window.location.origin}/api/v1/atlas/tiles/regions/ADMIN1/{z}/{x}/{y}.mvt?countryCode=TR`,
    ]);
    expect(setFilter).toHaveBeenCalledWith("atlas-countries-fill", ["!=", ["get", "code"], "TR"]);
    expect(setLayoutProperty).toHaveBeenCalledWith("atlas-admin1-fill", "visibility", "visible");
    expect(setLayoutProperty).toHaveBeenCalledWith("atlas-admin1-outline", "visibility", "visible");
  });

  it("keeps the country fill when the selected country has no child regions", () => {
    const { map, setFilter, setTiles, setLayoutProperty } = fakeMap();

    showAdmin1Country(map, "CYN", false);

    expect(setTiles).not.toHaveBeenCalled();
    expect(setFilter).toHaveBeenCalledWith("atlas-countries-fill", null);
    expect(setLayoutProperty).toHaveBeenCalledWith("atlas-admin1-fill", "visibility", "none");
  });

  it("restores country fill and hides region layers on reset", () => {
    const { map, setFilter, setLayoutProperty } = fakeMap();

    showAdmin1Country(map, "", false);

    expect(setFilter).toHaveBeenCalledWith("atlas-countries-fill", null);
    expect(setLayoutProperty).toHaveBeenCalledWith("atlas-admin1-fill", "visibility", "none");
    expect(setLayoutProperty).toHaveBeenCalledWith("atlas-admin1-outline", "visibility", "none");
  });

  it("keeps cached admin1 tiles when the url is unchanged and swaps on country change", () => {
    const setTiles = vi.fn();
    let tiles: string[] = [];
    setTiles.mockImplementation((next: string[]) => {
      tiles = next;
    });
    const map = {
      getLayer: vi.fn(() => ({})),
      getSource: vi.fn(() => ({
        setTiles,
        setData: vi.fn(),
        get tiles() {
          return tiles;
        },
      })),
      setFilter: vi.fn(),
      setLayoutProperty: vi.fn(),
    } as unknown as MapLibreMap;

    showAdmin1Country(map, "TR", true);
    expect(setTiles).toHaveBeenCalledTimes(1);

    showAdmin1Country(map, "TR", true);
    expect(setTiles).toHaveBeenCalledTimes(1);

    showAdmin1Country(map, "IT", true);
    expect(setTiles).toHaveBeenCalledTimes(2);
    expect(setTiles).toHaveBeenLastCalledWith([
      `${window.location.origin}/api/v1/atlas/tiles/regions/ADMIN1/{z}/{x}/{y}.mvt?countryCode=IT`,
    ]);
  });
});

describe("category icon visibility rule", () => {
  it("keeps clean pins at world zoom and shows icons from region zoom", () => {
    expect(shouldShowCategoryIcons(2, "")).toBe(false);
    expect(shouldShowCategoryIcons(CATEGORY_ICON_MIN_ZOOM - 0.01, "")).toBe(false);
    expect(shouldShowCategoryIcons(CATEGORY_ICON_MIN_ZOOM, "")).toBe(true);
    expect(shouldShowCategoryIcons(14, "")).toBe(true);
  });

  it("shows icons whenever a region is selected even at country zoom", () => {
    expect(shouldShowCategoryIcons(4, "ADMIN1")).toBe(true);
    expect(shouldShowCategoryIcons(4, "COUNTRY")).toBe(false);
  });

  it("toggles the icon layer visibility", () => {
    const { map, setLayoutProperty } = fakeMap();

    setCategoryIconVisibility(map, false);
    expect(setLayoutProperty).toHaveBeenCalledWith("atlas-places-icons", "visibility", "none");

    setCategoryIconVisibility(map, true);
    expect(setLayoutProperty).toHaveBeenLastCalledWith(
      "atlas-places-icons",
      "visibility",
      "visible",
    );
  });
});

describe("cluster styling", () => {
  it("uses one consistent brand slate-teal cluster color", () => {
    expect(CLUSTER_COLOR).toBe("#214C5A");
  });
});

describe("setFocusedCity", () => {
  it("updates and clears the focused city GeoJSON source", () => {
    const { map, setData } = fakeMap();

    setFocusedCity(map, { lng: 19.9366, lat: 50.0614 });
    expect(setData).toHaveBeenCalledWith({
      type: "FeatureCollection",
      features: [
        {
          type: "Feature",
          geometry: { type: "Point", coordinates: [19.9366, 50.0614] },
          properties: {},
        },
      ],
    });

    setFocusedCity(map, null);
    expect(setData).toHaveBeenLastCalledWith({
      type: "FeatureCollection",
      features: [],
    });
  });
});

describe("hydrateAtlasStyle", () => {
  it("restores the projection before computing icon visibility and emitting the viewport", () => {
    const calls: string[] = [];
    const dataset: Record<string, string> = {};
    const map = {
      hasImage: vi.fn(() => true),
      getSource: vi.fn(() => ({ setData: vi.fn(() => calls.push("setData")) })),
      getLayer: vi.fn(() => ({})),
      setProjection: vi.fn(() => calls.push("setProjection")),
      setFilter: vi.fn(() => calls.push("setFilter")),
      setLayoutProperty: vi.fn((id: string) => calls.push(`layout:${id}`)),
      setFeatureState: vi.fn(() => calls.push("setFeatureState")),
      removeFeatureState: vi.fn(() => calls.push("removeFeatureState")),
      getZoom: vi.fn(() => 3),
      getContainer: vi.fn(() => ({ dataset })),
    } as unknown as MapLibreMap;
    const state: AtlasMapSyncState = {
      projection: "globe",
      places: [],
      colorBy: "status",
      listPreferences: new Map(),
      selectedPlaceId: null,
      highlightedPlaceIds: [],
      focusedCity: null,
      selectedCountryCode: "",
      selectedRegionLevel: "",
      selectedRegionCode: "",
      countrySummaries: [],
      admin1Summaries: [],
    };
    const emitViewport = vi.fn(() => calls.push("emitViewport"));

    hydrateAtlasStyle(map, state, emitViewport);

    expect(calls[0]).toBe("setProjection");
    expect(calls.indexOf("setProjection")).toBeLessThan(calls.indexOf("layout:atlas-places-icons"));
    expect(calls[calls.length - 1]).toBe("emitViewport");
    expect(dataset.styleLoaded).toBe("true");
    expect(dataset.projection).toBe("globe");
    expect(dataset.iconVisibility).toBe("hidden");
  });
});
