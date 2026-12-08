import { Map as MapLibreMap, type Point, type StyleSpecification, setWorkerUrl } from "maplibre-gl";
import maplibreWorkerUrl from "maplibre-gl/dist/maplibre-gl-worker.mjs?url";
import {
  type Ref,
  type RefObject,
  useEffect,
  useEffectEvent,
  useImperativeHandle,
  useMemo,
  useRef,
  useState,
} from "react";
import type { AtlasPlaceView, ListFacetView, RegionLevel } from "../../api/client";
import { PAPER } from "./atlasPalette";
import {
  computeMapPadding,
  type GeoBounds,
  isFittableBounds,
  type MapOverlays,
} from "./mapGeometry";
import {
  type AtlasMapSyncState,
  clusterExpansionZoom,
  hitAt,
  hydrateAtlasStyle,
  type MapHit,
  type RegionSelection,
  STREET_ZOOM,
  setCategoryIconVisibility,
  shouldShowCategoryIcons,
  syncAtlasMap,
} from "./mapLayers";
import { toListPreferences } from "./pinColors";
import { registerCategoryPinIcon } from "./pinIcons";
import { useAreaDragBox } from "./useAreaDragBox";
import type { AtlasColorBy, AtlasProjection, MapBasemap } from "./viewState";

setWorkerUrl(maplibreWorkerUrl);

export interface MapViewport extends GeoBounds {
  zoom: number;
}

export interface AtlasMapHandle {
  flyTo: (point: { lng: number; lat: number }, overlays: MapOverlays, targetZoom?: number) => void;
  fitBounds: (bounds: GeoBounds, overlays: MapOverlays) => void;
  resetView: () => void;
}

interface AtlasMapViewProps extends RegionSelection {
  ref: Ref<AtlasMapHandle>;
  projection: AtlasProjection;
  basemap: MapBasemap;
  places: readonly AtlasPlaceView[];
  focusedCity: { lng: number; lat: number } | null;
  selectedPlaceId: string | null;
  highlightedPlaceIds: readonly string[];
  areaSelectMode: boolean;
  colorBy: AtlasColorBy;
  lists: readonly ListFacetView[];
  onSelectPlace: (placeId: string) => void;
  onSelectRegion: (level: RegionLevel, code: string) => void;
  onViewportChange: (viewport: MapViewport) => void;
  onSelectAreaPlaces: (places: AtlasPlaceView[]) => void;
}

const OFFLINE_STYLE: StyleSpecification = {
  version: 8,
  sources: {},
  layers: [{ id: "background", type: "background", paint: { "background-color": PAPER } }],
};
const STYLE_BY_BASEMAP: Readonly<Record<MapBasemap, string | StyleSpecification>> = {
  atlas: "https://tiles.openfreemap.org/styles/positron",
  street: "https://tiles.openfreemap.org/styles/liberty",
  offline: OFFLINE_STYLE,
};
const DEFAULT_CENTER: [number, number] = [12, 34];
const DEFAULT_ZOOM = 1.4;
const MIN_FOCUS_ZOOM = 14;
const MIN_FIT_BOUNDS_PADDING = 48;
const FLY_CURVE = 1.35;
const EASE_MS = { cluster: 500, focus: 950, reset: 700, fit: 750 } as const;

function easeDuration(ms: number): number {
  return window.matchMedia?.("(prefers-reduced-motion: reduce)").matches ? 0 : ms;
}

function viewportOf(map: MapLibreMap): MapViewport {
  const bounds = map.getBounds();
  return {
    zoom: map.getZoom(),
    minLng: bounds.getWest(),
    minLat: bounds.getSouth(),
    maxLng: bounds.getEast(),
    maxLat: bounds.getNorth(),
  };
}

function overlayPadding(map: MapLibreMap, overlays: MapOverlays, minimum = 0) {
  const container = map.getContainer();
  return computeMapPadding(
    { ...overlays, viewportWidth: container.clientWidth, viewportHeight: container.clientHeight },
    minimum,
  );
}

function clearMapDataset(container: HTMLElement): void {
  delete container.dataset.mapLoaded;
  delete container.dataset.styleLoaded;
  delete container.dataset.projection;
  delete container.dataset.basemap;
  delete container.dataset.zoom;
  delete container.dataset.colorBy;
  delete container.dataset.iconVisibility;
}

function styledMap(
  mapRef: RefObject<MapLibreMap | null>,
  styleLoadedRef: RefObject<boolean>,
  styleRevision: number,
): MapLibreMap | null {
  return styleRevision > 0 && styleLoadedRef.current ? mapRef.current : null;
}

function createMapHandle(mapRef: RefObject<MapLibreMap | null>): AtlasMapHandle {
  const withMap = (run: (map: MapLibreMap) => void) => {
    if (mapRef.current) {
      run(mapRef.current);
    }
  };
  return {
    flyTo: (point, overlays, targetZoom) =>
      withMap((map) => {
        map.stop();
        map.flyTo({
          center: [point.lng, point.lat],
          zoom: targetZoom ?? Math.max(map.getZoom(), MIN_FOCUS_ZOOM),
          padding: overlayPadding(map, overlays),
          curve: FLY_CURVE,
          duration: easeDuration(EASE_MS.focus),
        });
      }),
    fitBounds: (bounds, overlays) =>
      withMap((map) => {
        if (isFittableBounds(bounds)) {
          map.stop();
          map.fitBounds(
            [
              [bounds.minLng, bounds.minLat],
              [bounds.maxLng, bounds.maxLat],
            ],
            {
              padding: overlayPadding(map, overlays, MIN_FIT_BOUNDS_PADDING),
              maxZoom: STREET_ZOOM,
              duration: easeDuration(EASE_MS.fit),
            },
          );
        }
      }),
    resetView: () =>
      withMap((map) => {
        map.stop();
        map.easeTo({
          center: DEFAULT_CENTER,
          zoom: DEFAULT_ZOOM,
          bearing: 0,
          pitch: 0,
          padding: { top: 0, right: 0, bottom: 0, left: 0 },
          duration: easeDuration(EASE_MS.reset),
        });
      }),
  };
}

type AtlasMapHandlers = {
  onStyleImageMissing: (map: MapLibreMap, id: string) => void;
  onStyleLoad: (map: MapLibreMap) => void;
  onMoveEnd: (map: MapLibreMap) => void;
  onClick: (map: MapLibreMap, point: Point) => void;
  onMouseMove: (map: MapLibreMap, point: Point) => void;
};

function mountAtlasMap(container: HTMLElement, handlers: AtlasMapHandlers) {
  const map = new MapLibreMap({
    container,
    center: DEFAULT_CENTER,
    zoom: DEFAULT_ZOOM,
    boxZoom: false,
    attributionControl: { compact: true },
  });
  let hoverFrame = 0;
  map.on("styleimagemissing", (event) => handlers.onStyleImageMissing(map, event.id));
  map.on("style.load", () => handlers.onStyleLoad(map));
  map.once("load", () => {
    container.dataset.mapLoaded = "true";
  });
  map.on("moveend", () => handlers.onMoveEnd(map));
  map.on("click", (event) => handlers.onClick(map, event.point));
  map.on("mousemove", (event) => {
    cancelAnimationFrame(hoverFrame);
    hoverFrame = requestAnimationFrame(() => handlers.onMouseMove(map, event.point));
  });
  return {
    map,
    dispose: () => cancelAnimationFrame(hoverFrame),
  };
}

function useAtlasSyncState(props: AtlasMapViewProps): AtlasMapSyncState {
  const listPreferences = useMemo(() => toListPreferences(props.lists), [props.lists]);
  return useMemo<AtlasMapSyncState>(
    () => ({
      projection: props.projection,
      places: props.places,
      colorBy: props.colorBy,
      listPreferences,
      selectedPlaceId: props.selectedPlaceId,
      highlightedPlaceIds: props.highlightedPlaceIds,
      focusedCity: props.focusedCity,
      selectedCountryCode: props.selectedCountryCode,
      selectedRegionLevel: props.selectedRegionLevel,
      selectedRegionCode: props.selectedRegionCode,
      countrySummaries: props.countrySummaries,
      admin1Summaries: props.admin1Summaries,
    }),
    [
      props.projection,
      props.places,
      props.colorBy,
      listPreferences,
      props.selectedPlaceId,
      props.highlightedPlaceIds,
      props.focusedCity,
      props.selectedCountryCode,
      props.selectedRegionLevel,
      props.selectedRegionCode,
      props.countrySummaries,
      props.admin1Summaries,
    ],
  );
}

function useAtlasMapInstance(props: AtlasMapViewProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<MapLibreMap | null>(null);
  const styleLoadedRef = useRef(false);
  const suppressNextClickRef = useRef(false);
  const [styleRevision, setStyleRevision] = useState(0);
  const syncState = useAtlasSyncState(props);

  const emitViewport = useEffectEvent((map: MapLibreMap) => {
    const viewport = viewportOf(map);
    map.getContainer().dataset.zoom = viewport.zoom.toFixed(2);
    const iconsVisible = shouldShowCategoryIcons(viewport.zoom, syncState.selectedRegionLevel);
    setCategoryIconVisibility(map, iconsVisible);
    map.getContainer().dataset.iconVisibility = iconsVisible ? "visible" : "hidden";
    props.onViewportChange(viewport);
  });

  const zoomToCluster = (map: MapLibreMap, hit: Extract<MapHit, { kind: "cluster" }>) => {
    void clusterExpansionZoom(map, hit.clusterId)?.then((zoom) => {
      if (mapRef.current === map) {
        map.easeTo({ center: hit.center, zoom, duration: easeDuration(EASE_MS.cluster) });
      }
    });
  };

  const handleMapClick = useEffectEvent((map: MapLibreMap, point: Point) => {
    if (suppressNextClickRef.current) {
      suppressNextClickRef.current = false;
      return;
    }
    const hit = hitAt(map, point, syncState.selectedCountryCode);
    if (hit?.kind === "place") {
      props.onSelectPlace(hit.placeId);
    } else if (hit?.kind === "region") {
      props.onSelectRegion(hit.level, hit.code);
    } else if (hit?.kind === "cluster") {
      zoomToCluster(map, hit);
    }
  });

  const updateHoverCursor = useEffectEvent((map: MapLibreMap, point: Point) => {
    const hovered =
      !props.areaSelectMode && hitAt(map, point, syncState.selectedCountryCode) !== null;
    map.getCanvas().style.cursor = props.areaSelectMode ? "crosshair" : hovered ? "pointer" : "";
  });

  const hydrateStyle = useEffectEvent((map: MapLibreMap) => {
    styleLoadedRef.current = true;
    hydrateAtlasStyle(map, syncState, emitViewport);
    setStyleRevision((revision) => revision + 1);
  });

  useImperativeHandle(props.ref, () => createMapHandle(mapRef), []);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) {
      return;
    }
    const { map, dispose } = mountAtlasMap(container, {
      onStyleImageMissing: registerCategoryPinIcon,
      onStyleLoad: hydrateStyle,
      onMoveEnd: emitViewport,
      onClick: handleMapClick,
      onMouseMove: updateHoverCursor,
    });
    mapRef.current = map;
    return () => {
      dispose();
      styleLoadedRef.current = false;
      mapRef.current = null;
      map.remove();
      clearMapDataset(container);
    };
  }, []);

  useEffect(() => {
    const map = mapRef.current;
    if (!map) {
      return;
    }
    styleLoadedRef.current = false;
    delete map.getContainer().dataset.styleLoaded;
    map.getContainer().dataset.basemap = props.basemap;
    map.setStyle(STYLE_BY_BASEMAP[props.basemap], { diff: false });
  }, [props.basemap]);

  useEffect(() => {
    const map = styledMap(mapRef, styleLoadedRef, styleRevision);
    if (map) {
      syncAtlasMap(map, syncState);
    }
  }, [syncState, styleRevision]);

  const selectionRect = useAreaDragBox({
    containerRef,
    mapRef,
    styleLoadedRef,
    suppressNextClickRef,
    areaSelectMode: props.areaSelectMode,
    places: props.places,
    projection: props.projection,
    onSelectAreaPlaces: props.onSelectAreaPlaces,
  });

  return { containerRef, selectionRect };
}

export function AtlasMapView(props: AtlasMapViewProps) {
  const { containerRef, selectionRect } = useAtlasMapInstance(props);
  return (
    <section className="relative h-full w-full" aria-label="MeanderAtlas world globe">
      <div ref={containerRef} data-testid="atlas-map-canvas" className="h-full w-full" />
      {selectionRect &&
        selectionRect.maxX > selectionRect.minX &&
        selectionRect.maxY > selectionRect.minY && (
          <div
            data-testid="area-selection-box"
            className="pointer-events-none absolute z-10 rounded border-2 border-dashed border-atlas-accent bg-atlas-accent/15"
            style={{
              left: selectionRect.minX,
              top: selectionRect.minY,
              width: selectionRect.maxX - selectionRect.minX,
              height: selectionRect.maxY - selectionRect.minY,
            }}
          />
        )}
    </section>
  );
}
