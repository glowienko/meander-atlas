import type { Map as MapLibreMap } from "maplibre-gl";
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  type AtlasMapSyncState,
  CATEGORY_ICON_MIN_ZOOM,
  CLUSTER_COLOR,
  hydrateAtlasStyle,
  resetDemoRegionsCacheForTests,
  setCategoryIconVisibility,
  setFocusedCity,
  shouldShowCategoryIcons,
  showAdmin1Country,
  syncAtlasMap,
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

function emptyHydrateState(): AtlasMapSyncState {
  return {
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
}

function demoRegionsGeoJson() {
  return {
    type: "FeatureCollection",
    features: [
      {
        type: "Feature",
        properties: { code: "IT", level: "COUNTRY", countryCode: "IT", name: "Italy" },
        geometry: { type: "Point", coordinates: [12.5, 42.5] },
      },
      {
        type: "Feature",
        properties: { code: "IT-RM", level: "ADMIN1", countryCode: "IT", name: "Roma" },
        geometry: { type: "Point", coordinates: [12.5, 41.9] },
      },
    ],
  };
}

function demoItalyState(): AtlasMapSyncState {
  return {
    ...emptyHydrateState(),
    selectedCountryCode: "IT",
    selectedRegionLevel: "COUNTRY",
    selectedRegionCode: "IT",
    countrySummaries: [
      {
        id: "it-id",
        level: "COUNTRY",
        code: "IT",
        countryCode: "IT",
        name: "Italy",
        minLng: 6,
        minLat: 35,
        maxLng: 19,
        maxLat: 47,
        totalPlaces: 15,
        visitedPlaces: 9,
        unvisitedPlaces: 5,
        needsTriagePlaces: 1,
        completionRatio: 0.6,
      },
    ],
    admin1Summaries: [
      {
        id: "rm-id",
        level: "ADMIN1",
        code: "IT-RM",
        countryCode: "IT",
        name: "Roma",
        minLng: 11,
        minLat: 41,
        maxLng: 14,
        maxLat: 43,
        totalPlaces: 3,
        visitedPlaces: 3,
        unvisitedPlaces: 0,
        needsTriagePlaces: 0,
        completionRatio: 1,
      },
    ],
  };
}

function fakeDemoMap() {
  let addedSources: Record<string, unknown> = {};
  let addedLayers: Array<Record<string, unknown>> = [];
  let setDataBySource = new Map<string, ReturnType<typeof vi.fn>>();
  const removeFeatureState = vi.fn();
  const setFeatureState = vi.fn();
  const dataset: Record<string, string> = {};
  const map = {
    hasImage: vi.fn(() => true),
    getStyle: vi.fn(() => ({ layers: [], glyphs: undefined })),
    addSource: vi.fn((id: string, spec: unknown) => {
      addedSources[id] = spec;
      setDataBySource.set(id, vi.fn());
    }),
    addLayer: vi.fn((layer: Record<string, unknown>) => {
      addedLayers.push(layer);
    }),
    getSource: vi.fn((id: string) =>
      setDataBySource.has(id) ? { setData: setDataBySource.get(id) } : undefined,
    ),
    getLayer: vi.fn(() => ({})),
    setProjection: vi.fn(),
    setFilter: vi.fn(),
    setLayoutProperty: vi.fn(),
    setFeatureState,
    removeFeatureState,
    getZoom: vi.fn(() => 2),
    getContainer: vi.fn(() => ({ dataset })),
  } as unknown as MapLibreMap;

  const resetStyle = () => {
    addedSources = {};
    addedLayers = [];
    setDataBySource = new Map<string, ReturnType<typeof vi.fn>>();
  };

  return {
    map,
    removeFeatureState,
    setFeatureState,
    resetStyle,
    getAddedSources: () => addedSources,
    getAddedLayers: () => addedLayers,
    getSetData: (id: string) => setDataBySource.get(id),
    getDataset: () => dataset,
  };
}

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
    const emitViewport = vi.fn(() => calls.push("emitViewport"));

    hydrateAtlasStyle(map, emptyHydrateState(), emitViewport);

    expect(calls[0]).toBe("setProjection");
    expect(calls.indexOf("setProjection")).toBeLessThan(calls.indexOf("layout:atlas-places-icons"));
    expect(calls[calls.length - 1]).toBe("emitViewport");
    expect(dataset.styleLoaded).toBe("true");
    expect(dataset.projection).toBe("globe");
    expect(dataset.iconVisibility).toBe("hidden");
  });
});

describe("demo GeoJSON seam", () => {
  afterEach(() => {
    vi.unstubAllEnvs();
    vi.unstubAllGlobals();
    resetDemoRegionsCacheForTests();
  });

  it("uses GeoJSON sources without source-layer or MVT URLs in demo mode", async () => {
    vi.stubEnv("VITE_DEMO_MODE", "true");
    const geoJson = demoRegionsGeoJson();
    const fetchMock = vi.fn(async () => ({ ok: true, json: async () => geoJson }));
    vi.stubGlobal("fetch", fetchMock);
    const harness = fakeDemoMap();

    hydrateAtlasStyle(harness.map, demoItalyState(), vi.fn());
    await vi.waitFor(() => {
      expect(harness.getSetData("atlas-countries")).toHaveBeenCalledWith({
        type: "FeatureCollection",
        features: [geoJson.features[0]],
      });
      expect(harness.getSetData("atlas-admin1")).toHaveBeenCalledWith({
        type: "FeatureCollection",
        features: [geoJson.features[1]],
      });
    });

    const addedSources = harness.getAddedSources();
    expect(fetchMock).toHaveBeenCalledWith("/demo/regions-demo.geojson");
    expect(addedSources["atlas-countries"]).toMatchObject({ type: "geojson", promoteId: "code" });
    expect(addedSources["atlas-admin1"]).toMatchObject({ type: "geojson", promoteId: "code" });
    const regionLayers = harness
      .getAddedLayers()
      .filter((layer) => layer.source === "atlas-countries" || layer.source === "atlas-admin1");
    expect(regionLayers.length).toBe(4);
    for (const layer of regionLayers) {
      expect(layer).not.toHaveProperty("source-layer");
    }
    for (const [target] of harness.removeFeatureState.mock.calls) {
      expect(target).not.toHaveProperty("sourceLayer");
    }
    for (const [target] of harness.setFeatureState.mock.calls) {
      expect(target).not.toHaveProperty("sourceLayer");
    }
  });

  it("repopulates admin1 GeoJSON source after a basemap style reload on the same map", async () => {
    vi.stubEnv("VITE_DEMO_MODE", "true");
    const geoJson = demoRegionsGeoJson();
    const fetchMock = vi.fn(async () => ({ ok: true, json: async () => geoJson }));
    vi.stubGlobal("fetch", fetchMock);
    const harness = fakeDemoMap();
    const state = demoItalyState();

    hydrateAtlasStyle(harness.map, state, vi.fn());
    await vi.waitFor(() => {
      expect(harness.getSetData("atlas-admin1")).toHaveBeenCalledWith({
        type: "FeatureCollection",
        features: [geoJson.features[1]],
      });
    });

    harness.resetStyle();
    hydrateAtlasStyle(harness.map, state, vi.fn());

    expect(harness.getAddedSources()["atlas-countries"]).toMatchObject({
      type: "geojson",
      data: { type: "FeatureCollection", features: [geoJson.features[0]] },
    });
    expect(harness.getSetData("atlas-admin1")).toHaveBeenCalledWith({
      type: "FeatureCollection",
      features: [geoJson.features[1]],
    });
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("logs an error instead of swallowing failed demo region fetches", async () => {
    vi.stubEnv("VITE_DEMO_MODE", "true");
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({ ok: false, status: 404 })),
    );
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => undefined);
    const harness = fakeDemoMap();

    hydrateAtlasStyle(harness.map, emptyHydrateState(), vi.fn());
    await vi.waitFor(() => {
      expect(errorSpy).toHaveBeenCalledWith(
        "Failed to load demo regions:",
        expect.objectContaining({ message: "Failed to load demo regions: 404" }),
      );
    });
    errorSpy.mockRestore();
  });

  it("populates both countries and admin1 on retry after an initial failed fetch", async () => {
    vi.stubEnv("VITE_DEMO_MODE", "true");
    const geoJson = demoRegionsGeoJson();
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({ ok: false, status: 503 })
      .mockResolvedValueOnce({ ok: true, json: async () => geoJson });
    vi.stubGlobal("fetch", fetchMock);
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => undefined);
    const harness = fakeDemoMap();

    hydrateAtlasStyle(harness.map, emptyHydrateState(), vi.fn());
    await vi.waitFor(() => {
      expect(errorSpy).toHaveBeenCalledWith(
        "Failed to load demo regions:",
        expect.objectContaining({ message: "Failed to load demo regions: 503" }),
      );
    });
    expect(harness.getSetData("atlas-countries")).not.toHaveBeenCalled();
    expect(harness.getDataset().admin1Loaded).toBeUndefined();

    syncAtlasMap(harness.map, demoItalyState());
    await vi.waitFor(() => {
      expect(harness.getSetData("atlas-countries")).toHaveBeenCalledWith({
        type: "FeatureCollection",
        features: [geoJson.features[0]],
      });
      expect(harness.getSetData("atlas-admin1")).toHaveBeenCalledWith({
        type: "FeatureCollection",
        features: [geoJson.features[1]],
      });
    });
    expect(harness.getDataset().admin1Loaded).toBe("true");
    expect(fetchMock).toHaveBeenCalledTimes(2);
    errorSpy.mockRestore();
  });
});
