import type {
  ExpressionSpecification,
  FilterSpecification,
  GeoJSONSource,
  LayerSpecification,
  Map as MapLibreMap,
  PointLike,
  VectorSourceSpecification,
  VectorTileSource,
} from "maplibre-gl";
import type { AtlasPlaceView, RegionLevel, RegionSummaryView } from "../../../api/client";
import { publicAssetUrl } from "../../../demo/demoMode";
import type { AtlasColorBy, AtlasProjection, RegionScope } from "../state/viewState";
import { ACCENT, INK, PAPER, SLATE_TEAL, STATUS_COLORS, withAlpha } from "./atlasPalette";
import { type ListPreferences, pinPaint } from "./pinColors";
import { pinIconId, registerCategoryPinIcons } from "./pinIcons";

export const STREET_ZOOM = 9;
export const CATEGORY_ICON_MIN_ZOOM = 8;
export const CLUSTER_COLOR = SLATE_TEAL;
const PLACE_DETAIL_ZOOM = 12;

const CLUSTER_RADIUS_PX = 44;
const COUNTRIES_SOURCE_ID = "atlas-countries";
const ADMIN1_SOURCE_ID = "atlas-admin1";
const FOCUSED_CITY_SOURCE_ID = "atlas-focused-city";
const PLACES_SOURCE_ID = "atlas-places";
const SOURCE_LAYER_REGIONS = "regions";

const LAYER = {
  countriesFill: "atlas-countries-fill",
  countriesOutline: "atlas-countries-outline",
  admin1Fill: "atlas-admin1-fill",
  admin1Outline: "atlas-admin1-outline",
  focusedCityRing: "atlas-focused-city-ring",
  focusedCityDot: "atlas-focused-city-dot",
  clusters: "atlas-places-clusters",
  clusterCount: "atlas-places-cluster-count",
  selected: "atlas-places-selected",
  areaSelected: "atlas-places-area-selected",
  pins: "atlas-places-pins",
  icons: "atlas-places-icons",
  labels: "atlas-places-labels",
} as const;

const ADMIN1_LAYERS = [LAYER.admin1Fill, LAYER.admin1Outline];

export type MapHit =
  | { kind: "place"; placeId: string }
  | { kind: "cluster"; clusterId: number; center: [number, number] }
  | { kind: "region"; level: RegionLevel; code: string };

export interface RegionSelection {
  countrySummaries: readonly RegionSummaryView[];
  admin1Summaries: readonly RegionSummaryView[];
  selectedCountryCode: string;
  selectedRegionLevel: RegionScope | "";
  selectedRegionCode: string;
}

const NOT_CLUSTER: ExpressionSpecification = ["!", ["has", "point_count"]];
const IS_CLUSTER: ExpressionSpecification = ["has", "point_count"];
const HAS_VISITED: ExpressionSpecification = [
  ">",
  ["coalesce", ["feature-state", "visitedPlaces"], 0],
  0,
];
const HAS_PLACES: ExpressionSpecification = [
  ">",
  ["coalesce", ["feature-state", "totalPlaces"], 0],
  0,
];
const IS_SELECTED: ExpressionSpecification = ["boolean", ["feature-state", "selected"], false];

function byRole<T extends number | string>(highlight: T, favorite: T, fallback: T) {
  return [
    "match",
    ["get", "derivedRole"],
    ["PREFERRED_HOTEL", "MUST_SEE"],
    highlight,
    "FAVORITE",
    favorite,
    fallback,
  ] as ExpressionSpecification;
}

function regionTileUrl(level: RegionLevel, countryCode = ""): string {
  const base = `${window.location.origin}/api/v1/atlas/tiles/regions/${level}/{z}/{x}/{y}.mvt`;
  return countryCode.length > 0 ? `${base}?countryCode=${encodeURIComponent(countryCode)}` : base;
}

function regionSource(tiles: string[]): VectorSourceSpecification {
  return { type: "vector", tiles, promoteId: "code", minzoom: 0, maxzoom: 14 };
}

type GeoJsonData = Parameters<GeoJSONSource["setData"]>[0];
type GeoJsonFeatureCollection = Extract<GeoJsonData, { type: "FeatureCollection" }>;

const EMPTY_FEATURE_COLLECTION: GeoJsonFeatureCollection = {
  type: "FeatureCollection",
  features: [],
};

interface DemoRegionCollections {
  countries: GeoJsonFeatureCollection;
  admin1ByCountry: Map<string, GeoJsonFeatureCollection>;
}

let cachedDemoRegions: DemoRegionCollections | null = null;
let demoRegionsPromise: Promise<DemoRegionCollections | null> | null = null;
const loadedDemoCountries = new WeakSet<MapLibreMap>();
const activeDemoAdmin1Country = new WeakMap<MapLibreMap, string>();
const loadedDemoAdmin1Country = new WeakMap<MapLibreMap, string>();
const lastRegionSelection = new WeakMap<MapLibreMap, RegionSelection>();

function splitDemoRegions(collection: GeoJsonFeatureCollection): DemoRegionCollections {
  const countries: GeoJsonFeatureCollection["features"] = [];
  const admin1Buckets = new Map<string, GeoJsonFeatureCollection["features"]>();
  for (const feature of collection.features) {
    const level = feature.properties?.level;
    const countryCode = feature.properties?.countryCode;
    if (level === "COUNTRY") {
      countries.push(feature);
    } else if (level === "ADMIN1" && typeof countryCode === "string" && countryCode.length > 0) {
      const bucket = admin1Buckets.get(countryCode) ?? [];
      bucket.push(feature);
      admin1Buckets.set(countryCode, bucket);
    }
  }
  const admin1ByCountry = new Map<string, GeoJsonFeatureCollection>();
  for (const [countryCode, features] of admin1Buckets.entries()) {
    admin1ByCountry.set(countryCode, { type: "FeatureCollection", features });
  }
  return {
    countries: { type: "FeatureCollection", features: countries },
    admin1ByCountry,
  };
}

function loadDemoRegions(): Promise<DemoRegionCollections | null> {
  if (!demoRegionsPromise) {
    demoRegionsPromise = fetch(publicAssetUrl("demo/regions-demo.geojson"))
      .then((response) => {
        if (!response.ok) {
          throw new Error(`Failed to load demo regions: ${response.status}`);
        }
        return response.json() as Promise<GeoJsonFeatureCollection>;
      })
      .then((collection) => {
        const split = splitDemoRegions(collection);
        cachedDemoRegions = split;
        return split;
      })
      .catch((error: unknown) => {
        demoRegionsPromise = null;
        console.error("Failed to load demo regions:", error);
        return null;
      });
  }
  return demoRegionsPromise;
}

export function resetDemoRegionsCacheForTests(): void {
  cachedDemoRegions = null;
  demoRegionsPromise = null;
}

function regionFillLayer(
  id: string,
  source: string,
  opacity: { visited: number; completionBoost: number; bucketList: number },
  includeSourceLayer: boolean,
): LayerSpecification {
  return {
    id,
    type: "fill",
    source,
    ...(includeSourceLayer ? { "source-layer": SOURCE_LAYER_REGIONS } : {}),
    paint: {
      "fill-color": [
        "case",
        HAS_VISITED,
        STATUS_COLORS.VISITED,
        HAS_PLACES,
        STATUS_COLORS.UNVISITED,
        "transparent",
      ],
      "fill-opacity": [
        "interpolate",
        ["linear"],
        ["zoom"],
        STREET_ZOOM,
        [
          "case",
          HAS_VISITED,
          [
            "+",
            opacity.visited,
            ["*", ["coalesce", ["feature-state", "completionRatio"], 0], opacity.completionBoost],
          ],
          HAS_PLACES,
          opacity.bucketList,
          0,
        ],
        PLACE_DETAIL_ZOOM,
        0,
      ],
    },
  };
}

function regionOutlineLayer(
  id: string,
  source: string,
  lineColor: ExpressionSpecification,
  baseWidth: number,
  includeSourceLayer: boolean,
): LayerSpecification {
  return {
    id,
    type: "line",
    source,
    ...(includeSourceLayer ? { "source-layer": SOURCE_LAYER_REGIONS } : {}),
    paint: {
      "line-color": lineColor,
      "line-width": ["case", IS_SELECTED, 2, baseWidth],
    },
  };
}

function selectedPlaceFilter(placeId: string): FilterSpecification {
  return ["all", NOT_CLUSTER, ["==", ["get", "id"], placeId]];
}

function highlightedPlacesFilter(placeIds: readonly string[]): FilterSpecification {
  return ["all", NOT_CLUSTER, ["in", ["get", "id"], ["literal", [...placeIds]]]];
}

function placeRing(id: string, filter: FilterSpecification, radius: number, fillAlpha: number) {
  return {
    id,
    type: "circle",
    source: PLACES_SOURCE_ID,
    filter,
    paint: {
      "circle-radius": radius,
      "circle-color": withAlpha(ACCENT, fillAlpha),
      "circle-stroke-color": ACCENT,
      "circle-stroke-width": 2,
    },
  } satisfies LayerSpecification;
}

function buildRegionLayers(includeSourceLayer: boolean): readonly LayerSpecification[] {
  return [
    regionFillLayer(
      LAYER.countriesFill,
      COUNTRIES_SOURCE_ID,
      {
        visited: 0.16,
        completionBoost: 0.28,
        bucketList: 0.12,
      },
      includeSourceLayer,
    ),
    regionOutlineLayer(
      LAYER.countriesOutline,
      COUNTRIES_SOURCE_ID,
      [
        "case",
        IS_SELECTED,
        ACCENT,
        HAS_VISITED,
        withAlpha(ACCENT, 0.5),
        HAS_PLACES,
        withAlpha(STATUS_COLORS.UNVISITED, 0.55),
        withAlpha(INK, 0.08),
      ],
      0.8,
      includeSourceLayer,
    ),
    {
      ...regionFillLayer(
        LAYER.admin1Fill,
        ADMIN1_SOURCE_ID,
        {
          visited: 0.18,
          completionBoost: 0.3,
          bucketList: 0.14,
        },
        includeSourceLayer,
      ),
      layout: { visibility: "none" },
    },
    {
      ...regionOutlineLayer(
        LAYER.admin1Outline,
        ADMIN1_SOURCE_ID,
        ["case", IS_SELECTED, ACCENT, withAlpha(INK, 0.25)],
        0.9,
        includeSourceLayer,
      ),
      layout: { visibility: "none" },
    },
  ];
}

const FOCUSED_CITY_LAYERS: readonly LayerSpecification[] = [
  {
    id: LAYER.focusedCityRing,
    type: "circle",
    source: FOCUSED_CITY_SOURCE_ID,
    paint: {
      "circle-radius": 18,
      "circle-color": withAlpha(ACCENT, 0.14),
      "circle-stroke-color": ACCENT,
      "circle-stroke-width": 2,
    },
  },
  {
    id: LAYER.focusedCityDot,
    type: "circle",
    source: FOCUSED_CITY_SOURCE_ID,
    paint: {
      "circle-radius": 4.5,
      "circle-color": ACCENT,
      "circle-stroke-color": PAPER,
      "circle-stroke-width": 2,
    },
  },
];

const PLACE_LAYERS: readonly LayerSpecification[] = [
  {
    id: LAYER.clusters,
    type: "circle",
    source: PLACES_SOURCE_ID,
    filter: IS_CLUSTER,
    paint: {
      "circle-color": CLUSTER_COLOR,
      "circle-radius": ["step", ["get", "point_count"], 15, 25, 19, 100, 23],
      "circle-stroke-color": PAPER,
      "circle-stroke-width": 2,
    },
  },
  placeRing(LAYER.selected, selectedPlaceFilter(""), 13, 0.18),
  placeRing(LAYER.areaSelected, highlightedPlacesFilter([]), 12, 0.22),
  {
    id: LAYER.pins,
    type: "circle",
    source: PLACES_SOURCE_ID,
    filter: NOT_CLUSTER,
    paint: {
      "circle-color": ["get", "fillColor"],
      "circle-radius": byRole(7.5, 6.5, 5.5),
      "circle-stroke-color": ["get", "strokeColor"],
      "circle-stroke-width": ["get", "strokeWidth"],
    },
  },
  {
    id: LAYER.icons,
    type: "symbol",
    source: PLACES_SOURCE_ID,
    filter: ["all", NOT_CLUSTER, ["!=", ["get", "icon"], ""]],
    layout: {
      "icon-image": ["get", "icon"],
      "icon-size": byRole(1.0, 0.9, 0.8),
      "icon-allow-overlap": true,
      "icon-ignore-placement": true,
    },
  },
];

const TEXT_LAYERS: readonly LayerSpecification[] = [
  {
    id: LAYER.clusterCount,
    type: "symbol",
    source: PLACES_SOURCE_ID,
    filter: IS_CLUSTER,
    layout: {
      "text-field": "{point_count_abbreviated}",
      "text-font": ["Noto Sans Bold"],
      "text-size": 11,
    },
    paint: { "text-color": PAPER },
  },
  {
    id: LAYER.labels,
    type: "symbol",
    source: PLACES_SOURCE_ID,
    minzoom: PLACE_DETAIL_ZOOM,
    filter: NOT_CLUSTER,
    layout: {
      "text-field": ["get", "canonicalName"],
      "text-font": ["Noto Sans Regular"],
      "text-size": 11.5,
      "text-offset": [0, 1.35],
      "text-anchor": "top",
      "text-allow-overlap": false,
    },
    paint: { "text-color": INK, "text-halo-color": PAPER, "text-halo-width": 1.5 },
  },
];

function buildPlacesGeoJson(
  places: readonly AtlasPlaceView[],
  colorBy: AtlasColorBy,
  preferences: ListPreferences,
): GeoJsonData {
  return {
    type: "FeatureCollection",
    features: places.map((place) => {
      const paint = pinPaint(place, colorBy, preferences);
      return {
        type: "Feature",
        geometry: { type: "Point", coordinates: [place.lng, place.lat] },
        properties: {
          id: place.id,
          visitStatus: place.visitStatus,
          derivedRole: place.derivedRole,
          icon: pinIconId(place.category, place.subcategory),
          canonicalName: place.canonicalName,
          fillColor: paint.fill,
          strokeColor: paint.ring,
          strokeWidth: paint.strokeWidth,
        },
      };
    }),
  };
}

function buildFocusedCityGeoJson(city: { lng: number; lat: number } | null): GeoJsonData {
  return {
    type: "FeatureCollection",
    features: city
      ? [
          {
            type: "Feature",
            geometry: { type: "Point", coordinates: [city.lng, city.lat] },
            properties: {},
          },
        ]
      : [],
  };
}

function applyDemoAdmin1Data(
  map: MapLibreMap,
  countryCode: string,
  data: DemoRegionCollections,
): void {
  if (activeDemoAdmin1Country.get(map) !== countryCode) {
    return;
  }
  const source = map.getSource<GeoJSONSource>(ADMIN1_SOURCE_ID);
  if (!source) {
    return;
  }
  if (loadedDemoAdmin1Country.get(map) !== countryCode) {
    source.setData(data.admin1ByCountry.get(countryCode) ?? EMPTY_FEATURE_COLLECTION);
    loadedDemoAdmin1Country.set(map, countryCode);
  }
  map.getContainer().dataset.admin1Loaded = "true";
  const selection = lastRegionSelection.get(map);
  if (selection) {
    syncRegionFeatureStates(
      map,
      ADMIN1_SOURCE_ID,
      selection.admin1Summaries,
      selection.selectedRegionLevel === "ADMIN1" ? selection.selectedRegionCode : "",
    );
  }
}

function applyDemoRegions(
  map: MapLibreMap,
  data: DemoRegionCollections,
  admin1CountryCode?: string,
): void {
  if (!loadedDemoCountries.has(map)) {
    const countriesSource = map.getSource<GeoJSONSource>(COUNTRIES_SOURCE_ID);
    if (countriesSource) {
      countriesSource.setData(data.countries);
      loadedDemoCountries.add(map);
      const selection = lastRegionSelection.get(map);
      if (selection) {
        syncRegionFeatureStates(
          map,
          COUNTRIES_SOURCE_ID,
          selection.countrySummaries,
          selection.selectedCountryCode,
        );
      }
    }
  }
  if (admin1CountryCode) {
    applyDemoAdmin1Data(map, admin1CountryCode, data);
  }
}

function addAtlasLayers(map: MapLibreMap): void {
  if (map.getSource(PLACES_SOURCE_ID)) {
    return;
  }
  const demoMode = import.meta.env.VITE_DEMO_MODE === "true";
  const style = map.getStyle();
  const firstSymbolId = style.layers.find((layer) => layer.type === "symbol")?.id;
  if (demoMode) {
    loadedDemoCountries.delete(map);
    loadedDemoAdmin1Country.delete(map);
    delete map.getContainer().dataset.admin1Loaded;
    map.addSource(COUNTRIES_SOURCE_ID, {
      type: "geojson",
      data: cachedDemoRegions?.countries ?? EMPTY_FEATURE_COLLECTION,
      promoteId: "code",
    });
    if (cachedDemoRegions) {
      loadedDemoCountries.add(map);
    }
    map.addSource(ADMIN1_SOURCE_ID, {
      type: "geojson",
      data: EMPTY_FEATURE_COLLECTION,
      promoteId: "code",
    });
  } else {
    map.addSource(COUNTRIES_SOURCE_ID, regionSource([regionTileUrl("COUNTRY")]));
    map.addSource(ADMIN1_SOURCE_ID, regionSource([]));
  }
  map.addSource(FOCUSED_CITY_SOURCE_ID, {
    type: "geojson",
    data: buildFocusedCityGeoJson(null),
  });
  map.addSource(PLACES_SOURCE_ID, {
    type: "geojson",
    data: buildPlacesGeoJson([], "status", new Map()),
    cluster: true,
    clusterMaxZoom: PLACE_DETAIL_ZOOM,
    clusterRadius: CLUSTER_RADIUS_PX,
  });
  for (const layer of buildRegionLayers(!demoMode)) {
    map.addLayer(layer, firstSymbolId);
  }
  for (const layer of [
    ...FOCUSED_CITY_LAYERS,
    ...PLACE_LAYERS,
    ...(style.glyphs ? TEXT_LAYERS : []),
  ]) {
    map.addLayer(layer);
  }
  if (demoMode && !cachedDemoRegions) {
    void loadDemoRegions().then((data) => {
      if (data) {
        applyDemoRegions(map, data, activeDemoAdmin1Country.get(map));
      }
    });
  }
}

export function setFocusedCity(map: MapLibreMap, city: { lng: number; lat: number } | null): void {
  map.getSource<GeoJSONSource>(FOCUSED_CITY_SOURCE_ID)?.setData(buildFocusedCityGeoJson(city));
}

function setPlaces(
  map: MapLibreMap,
  places: readonly AtlasPlaceView[],
  colorBy: AtlasColorBy,
  preferences: ListPreferences,
): void {
  map
    .getSource<GeoJSONSource>(PLACES_SOURCE_ID)
    ?.setData(buildPlacesGeoJson(places, colorBy, preferences));
}

export function shouldShowCategoryIcons(
  zoom: number,
  selectedRegionLevel: RegionScope | "",
): boolean {
  return selectedRegionLevel === "ADMIN1" || zoom >= CATEGORY_ICON_MIN_ZOOM;
}

export function setCategoryIconVisibility(map: MapLibreMap, visible: boolean): void {
  if (map.getLayer(LAYER.icons)) {
    map.setLayoutProperty(LAYER.icons, "visibility", visible ? "visible" : "none");
  }
}

function setPlaceHighlights(
  map: MapLibreMap,
  selectedPlaceId: string | null,
  highlightedPlaceIds: readonly string[],
): void {
  if (map.getLayer(LAYER.selected) && map.getLayer(LAYER.areaSelected)) {
    map.setFilter(LAYER.selected, selectedPlaceFilter(selectedPlaceId ?? ""));
    map.setFilter(LAYER.areaSelected, highlightedPlacesFilter(highlightedPlaceIds));
  }
}

function updateDemoAdmin1Source(
  map: MapLibreMap,
  countryCode: string,
  admin1Active: boolean,
): void {
  activeDemoAdmin1Country.set(map, admin1Active ? countryCode : "");
  if (!admin1Active) {
    delete map.getContainer().dataset.admin1Loaded;
    return;
  }
  if (cachedDemoRegions) {
    applyDemoRegions(map, cachedDemoRegions, countryCode);
  } else {
    void loadDemoRegions().then((data) => {
      if (data) {
        applyDemoRegions(map, data, countryCode);
      }
    });
  }
}

function updateVectorAdmin1Source(map: MapLibreMap, countryCode: string): void {
  const source = map.getSource<VectorTileSource>(ADMIN1_SOURCE_ID);
  const nextTileUrl = regionTileUrl("ADMIN1", countryCode);
  if (source && source.tiles?.[0] !== nextTileUrl) {
    source.setTiles([nextTileUrl]);
  }
}

export function showAdmin1Country(
  map: MapLibreMap,
  countryCode: string,
  hasAdmin1Regions: boolean,
): void {
  const admin1Active = countryCode.length > 0 && hasAdmin1Regions;
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    updateDemoAdmin1Source(map, countryCode, admin1Active);
  } else if (admin1Active) {
    updateVectorAdmin1Source(map, countryCode);
  }
  for (const layerId of ADMIN1_LAYERS.filter((id) => map.getLayer(id))) {
    map.setLayoutProperty(layerId, "visibility", admin1Active ? "visible" : "none");
  }
  if (map.getLayer(LAYER.countriesFill)) {
    map.setFilter(LAYER.countriesFill, admin1Active ? ["!=", ["get", "code"], countryCode] : null);
  }
}

function syncRegionFeatureStates(
  map: MapLibreMap,
  source: string,
  summaries: readonly RegionSummaryView[],
  selectedCode: string,
): void {
  if (!map.getSource(source)) {
    return;
  }
  const sourceLayer =
    import.meta.env.VITE_DEMO_MODE === "true" ? undefined : { sourceLayer: SOURCE_LAYER_REGIONS };
  map.removeFeatureState({ source, ...sourceLayer });
  const states = summaries.some((summary) => summary.code === selectedCode)
    ? summaries
    : [...summaries, { code: selectedCode, totalPlaces: 0, visitedPlaces: 0, completionRatio: 0 }];
  for (const state of states.filter((summary) => summary.code.length > 0)) {
    map.setFeatureState(
      { source, ...sourceLayer, id: state.code },
      {
        totalPlaces: state.totalPlaces,
        visitedPlaces: state.visitedPlaces,
        completionRatio: state.completionRatio,
        selected: state.code === selectedCode,
      },
    );
  }
}

function syncRegionStates(map: MapLibreMap, selection: RegionSelection): void {
  lastRegionSelection.set(map, selection);
  syncRegionFeatureStates(
    map,
    COUNTRIES_SOURCE_ID,
    selection.countrySummaries,
    selection.selectedCountryCode,
  );
  syncRegionFeatureStates(
    map,
    ADMIN1_SOURCE_ID,
    selection.admin1Summaries,
    selection.selectedRegionLevel === "ADMIN1" ? selection.selectedRegionCode : "",
  );
}

export interface AtlasMapSyncState {
  projection: AtlasProjection;
  places: readonly AtlasPlaceView[];
  colorBy: AtlasColorBy;
  listPreferences: ListPreferences;
  selectedPlaceId: string | null;
  highlightedPlaceIds: readonly string[];
  focusedCity: { lng: number; lat: number } | null;
  selectedCountryCode: string;
  selectedRegionLevel: RegionScope | "";
  selectedRegionCode: string;
  countrySummaries: readonly RegionSummaryView[];
  admin1Summaries: readonly RegionSummaryView[];
}

function syncAdmin1Overlay(map: MapLibreMap, state: AtlasMapSyncState): void {
  const admin1Active = state.selectedCountryCode.length > 0 && state.admin1Summaries.length > 0;
  showAdmin1Country(map, state.selectedCountryCode, state.admin1Summaries.length > 0);
  map.getContainer().dataset.countryFill = admin1Active ? "hidden" : "visible";
}

export function syncAtlasMap(map: MapLibreMap, state: AtlasMapSyncState): void {
  map.setProjection({ type: state.projection });
  setPlaces(map, state.places, state.colorBy, state.listPreferences);
  setPlaceHighlights(map, state.selectedPlaceId, state.highlightedPlaceIds);
  setFocusedCity(map, state.focusedCity);
  syncAdmin1Overlay(map, state);
  syncRegionStates(map, {
    countrySummaries: state.countrySummaries,
    admin1Summaries: state.admin1Summaries,
    selectedCountryCode: state.selectedCountryCode,
    selectedRegionLevel: state.selectedRegionLevel,
    selectedRegionCode: state.selectedRegionCode,
  });
  const iconsVisible = shouldShowCategoryIcons(map.getZoom(), state.selectedRegionLevel);
  setCategoryIconVisibility(map, iconsVisible);
  const container = map.getContainer();
  container.dataset.styleLoaded = "true";
  container.dataset.projection = state.projection;
  container.dataset.colorBy = state.colorBy;
  container.dataset.iconVisibility = iconsVisible ? "visible" : "hidden";
}

export function hydrateAtlasStyle(
  map: MapLibreMap,
  state: AtlasMapSyncState,
  emitViewport: (map: MapLibreMap) => void,
): void {
  registerCategoryPinIcons(map);
  addAtlasLayers(map);
  syncAtlasMap(map, state);
  emitViewport(map);
}

function interactiveLayerIds(map: MapLibreMap, selectedCountryCode: string): string[] {
  return [
    LAYER.icons,
    LAYER.pins,
    LAYER.clusters,
    ...(selectedCountryCode.length > 0 ? [LAYER.admin1Fill] : []),
    LAYER.countriesFill,
  ].filter((layerId) => Boolean(map.getLayer(layerId)));
}

export function hitAt(
  map: MapLibreMap,
  point: PointLike,
  selectedCountryCode: string,
): MapHit | null {
  const layers = interactiveLayerIds(map, selectedCountryCode);
  const feature = layers.length > 0 ? map.queryRenderedFeatures(point, { layers })[0] : undefined;
  const layerId = feature?.layer.id;
  const { id, code, cluster_id: clusterId } = feature?.properties ?? {};
  if ((layerId === LAYER.icons || layerId === LAYER.pins) && typeof id === "string") {
    return { kind: "place", placeId: id };
  }
  if (layerId === LAYER.clusters && typeof clusterId === "number") {
    const [lng = 0, lat = 0] =
      feature?.geometry.type === "Point" ? feature.geometry.coordinates : [];
    return { kind: "cluster", clusterId, center: [lng, lat] };
  }
  if (
    (layerId === LAYER.admin1Fill || layerId === LAYER.countriesFill) &&
    typeof code === "string"
  ) {
    return { kind: "region", level: layerId === LAYER.admin1Fill ? "ADMIN1" : "COUNTRY", code };
  }
  return null;
}

export function clusterExpansionZoom(map: MapLibreMap, clusterId: number) {
  return map.getSource<GeoJSONSource>(PLACES_SOURCE_ID)?.getClusterExpansionZoom(clusterId);
}
