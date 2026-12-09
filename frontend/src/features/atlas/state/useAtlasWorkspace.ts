import { useQueryClient } from "@tanstack/react-query";
import {
  type Dispatch,
  type RefObject,
  type SetStateAction,
  useEffect,
  useEffectEvent,
  useMemo,
  useRef,
  useState,
} from "react";
import type {
  AtlasPlaceView,
  RegionLevel,
  SearchResultView,
  VisitStateSnapshotView,
} from "../../../api/client";
import type { AtlasMapHandle } from "../map/AtlasMapView";
import { boundsOfPlaces, isFittableBounds, type MapOverlays } from "../map/mapGeometry";
import type { FocusedCity } from "../panels/CityFocusPill";
import { regionDossierQuery } from "./useAtlasQueries";
import { type AtlasViewState, clearAtlasFilters, hasActiveFilters } from "./viewState";

type AtlasFocus =
  | { kind: "none" }
  | { kind: "place"; id: string; snapshot: AtlasPlaceView | null }
  | { kind: "city"; city: FocusedCity };

interface ToastState {
  message: string;
  snapshots: readonly VisitStateSnapshotView[];
}

interface BulkDialogState {
  id: number;
  title: string;
  subtitle?: string;
  places: AtlasPlaceView[];
}

const CITY_OMNIBOX_ZOOM = 10;
const NO_SNAPSHOTS: readonly VisitStateSnapshotView[] = Object.freeze([]);

function withSelectedPlace(
  places: readonly AtlasPlaceView[],
  selectedPlace: AtlasPlaceView | null,
): readonly AtlasPlaceView[] {
  if (!selectedPlace || places.some((place) => place.id === selectedPlace.id)) {
    return places;
  }
  return [...places, selectedPlace];
}

function fitPlacesOnMap(
  map: AtlasMapHandle | null,
  places: readonly AtlasPlaceView[],
  overlays: MapOverlays,
): void {
  const first = places[0];
  if (!map || !first) {
    return;
  }
  const bounds = boundsOfPlaces(places);
  const singlePoint =
    places.length === 1 ||
    (bounds !== null && bounds.minLng === bounds.maxLng && bounds.minLat === bounds.maxLat);
  if (singlePoint) {
    map.flyTo(first, overlays);
    return;
  }
  if (bounds && isFittableBounds(bounds)) {
    map.fitBounds(bounds, overlays);
    return;
  }
  map.resetView();
}

interface OmniboxDispatchTarget {
  places: readonly AtlasPlaceView[];
  onSelectRegion: (level: RegionLevel, code: string) => void;
  onFocusPlace: (place: AtlasPlaceView) => void;
  onFocusCity: (city: FocusedCity, targetZoom: number) => void;
  onRevealHiddenPlace: (result: SearchResultView) => void;
}

function dispatchOmniboxSelection(result: SearchResultView, target: OmniboxDispatchTarget) {
  if (result.kind === "CITY") {
    target.onFocusCity(
      {
        id: result.id,
        name: result.label,
        countryCode: result.sublabel ?? "",
        lat: result.lat,
        lng: result.lng,
      },
      result.zoom ?? CITY_OMNIBOX_ZOOM,
    );
    return;
  }
  if (result.kind === "PLACE") {
    const place = target.places.find((candidate) => candidate.id === result.id);
    if (place) {
      target.onFocusPlace(place);
      return;
    }
    target.onRevealHiddenPlace(result);
    return;
  }
  target.onSelectRegion(result.kind === "COUNTRY" ? "COUNTRY" : "ADMIN1", result.id);
}

function useAtlasSelection({
  places,
  dossierPlaces,
}: {
  places: readonly AtlasPlaceView[];
  dossierPlaces: readonly AtlasPlaceView[];
}) {
  const [focus, setFocus] = useState<AtlasFocus>({ kind: "none" });
  const selectedPlace = useMemo(() => {
    if (focus.kind !== "place") {
      return null;
    }
    const isSelected = (place: AtlasPlaceView) => place.id === focus.id;
    return places.find(isSelected) ?? dossierPlaces.find(isSelected) ?? focus.snapshot;
  }, [places, dossierPlaces, focus]);
  const focusedCity = focus.kind === "city" ? focus.city : null;
  const mapPlaces = useMemo(
    () => withSelectedPlace(places, selectedPlace),
    [places, selectedPlace],
  );
  return {
    focus,
    selectedPlace,
    focusedCity,
    mapPlaces,
    adoptPlace: (place: AtlasPlaceView) =>
      setFocus({ kind: "place", id: place.id, snapshot: place }),
    adoptCity: (city: FocusedCity) => setFocus({ kind: "city", city }),
    revealPlace: (placeId: string) => setFocus({ kind: "place", id: placeId, snapshot: null }),
    clearFocus: () => setFocus({ kind: "none" }),
    clearCity: () =>
      setFocus((previous) => (previous.kind === "city" ? { kind: "none" } : previous)),
    applyFocusPatch:
      <T>(updater: (place: AtlasPlaceView, result: T) => AtlasPlaceView) =>
      (result: T) =>
        setFocus((previous) => {
          if (previous.kind !== "place") {
            return previous;
          }
          const base = selectedPlace?.id === previous.id ? selectedPlace : previous.snapshot;
          return base ? { ...previous, snapshot: updater(base, result) } : previous;
        }),
  };
}

function useWorkspaceDialogs() {
  const [toast, setToast] = useState<ToastState | null>(null);
  const [bulkDialog, setBulkDialog] = useState<BulkDialogState | null>(null);
  const [areaSelectMode, setAreaSelectMode] = useState(false);
  const notify = (message: string, snapshots: readonly VisitStateSnapshotView[] = NO_SNAPSHOTS) =>
    setToast({ message, snapshots });
  const openBulkDialog = (dialog: Omit<BulkDialogState, "id">) =>
    setBulkDialog((previous) => ({ ...dialog, id: (previous?.id ?? 0) + 1 }));
  return {
    toast,
    bulkDialog,
    areaSelectMode,
    setAreaSelectMode,
    notify,
    openBulkDialog,
    closeBulkDialog: () => setBulkDialog(null),
    dismissToast: () => setToast(null),
  };
}

interface UseAtlasWorkspaceOptions {
  mapRef: RefObject<AtlasMapHandle | null>;
  viewState: AtlasViewState;
  setViewState: Dispatch<SetStateAction<AtlasViewState>>;
  places: readonly AtlasPlaceView[];
  dossierPlaces: readonly AtlasPlaceView[];
  headerOffset: number;
}

export function useAtlasWorkspace({
  mapRef,
  viewState,
  setViewState,
  places,
  dossierPlaces,
  headerOffset,
}: UseAtlasWorkspaceOptions) {
  const queryClient = useQueryClient();
  const selection = useAtlasSelection({ places, dossierPlaces });
  const dialogs = useWorkspaceDialogs();
  const fitRequestIdRef = useRef(0);
  const dossierOpen = viewState.regionLevel !== "" && viewState.regionCode.length > 0;

  const mapOverlays = (overrides: Partial<MapOverlays> = {}): MapOverlays => ({
    statsOpen: viewState.statsOpen,
    dossierOpen,
    placeDetailOpen: selection.selectedPlace !== null,
    topPadding: headerOffset,
    ...overrides,
  });

  const closeRegion = () => {
    fitRequestIdRef.current += 1;
    setViewState((previous) => ({ ...previous, regionLevel: "", regionCode: "" }));
  };

  const fitRegion = (level: RegionLevel, code: string) => {
    const requestId = ++fitRequestIdRef.current;
    queryClient.fetchQuery(regionDossierQuery(level, code)).then(
      ({ region }) => {
        if (fitRequestIdRef.current === requestId) {
          mapRef.current?.fitBounds(
            region,
            mapOverlays({ dossierOpen: true, placeDetailOpen: false }),
          );
        }
      },
      () => undefined,
    );
  };

  const fitInitialRegion = useEffectEvent(() => {
    if (viewState.regionLevel !== "") {
      fitRegion(viewState.regionLevel, viewState.regionCode);
    }
  });
  useEffect(() => fitInitialRegion(), []);

  const focusPlace = (place: AtlasPlaceView) => {
    fitRequestIdRef.current += 1;
    selection.adoptPlace(place);
    mapRef.current?.flyTo(place, mapOverlays({ placeDetailOpen: true }));
  };

  const focusCity = (city: FocusedCity, targetZoom: number) => {
    fitRequestIdRef.current += 1;
    closeRegion();
    selection.adoptCity(city);
    mapRef.current?.flyTo(
      { lng: city.lng, lat: city.lat },
      mapOverlays({ dossierOpen: false, placeDetailOpen: false }),
      targetZoom,
    );
  };

  const selectRegion = (level: RegionLevel, code: string) => {
    selection.clearFocus();
    setViewState((previous) => ({ ...previous, regionLevel: level, regionCode: code }));
    fitRegion(level, code);
  };

  const revealHiddenPlace = (result: SearchResultView) => {
    selection.revealPlace(result.id);
    if (hasActiveFilters(viewState)) {
      setViewState((previous) => clearAtlasFilters(previous));
      dialogs.notify(`Cleared filters to show ${result.label}`);
    }
    mapRef.current?.flyTo(
      { lng: result.lng, lat: result.lat },
      mapOverlays({ placeDetailOpen: true }),
      result.zoom,
    );
  };

  const omniboxSelect = (result: SearchResultView) =>
    dispatchOmniboxSelection(result, {
      places: selection.mapPlaces,
      onSelectRegion: selectRegion,
      onFocusPlace: focusPlace,
      onFocusCity: focusCity,
      onRevealHiddenPlace: revealHiddenPlace,
    });

  const selectPlaceById = (placeId: string) => {
    const place = selection.mapPlaces.find((candidate) => candidate.id === placeId);
    if (place) {
      focusPlace(place);
    }
  };

  const resetView = () => {
    fitRequestIdRef.current += 1;
    selection.clearFocus();
    dialogs.setAreaSelectMode(false);
    closeRegion();
    mapRef.current?.resetView();
  };

  const fitFilteredPlaces = () => {
    selection.clearCity();
    fitPlacesOnMap(mapRef.current, places, mapOverlays());
  };

  const selectAreaPlaces = (matched: AtlasPlaceView[]) => {
    dialogs.setAreaSelectMode(false);
    dialogs.openBulkDialog({
      title: `Selected area (${matched.length} place${matched.length === 1 ? "" : "s"})`,
      subtitle: "Review places inside the drawn area.",
      places: matched,
    });
  };

  const bulkEditFiltered = () =>
    dialogs.openBulkDialog({
      title: `Filtered places (${places.length})`,
      subtitle: "Update visit status or move matching places to a list.",
      places: [...places],
    });

  return {
    viewState,
    setViewState,
    ...selection,
    ...dialogs,
    omniboxSelect,
    focusPlace,
    selectPlaceById,
    selectRegion,
    closeRegion,
    resetView,
    fitFilteredPlaces,
    bulkEditFiltered,
    selectAreaPlaces,
    clearFilters: () => setViewState((previous) => clearAtlasFilters(previous)),
    toggleAreaSelect: () => dialogs.setAreaSelectMode((previous) => !previous),
  };
}
