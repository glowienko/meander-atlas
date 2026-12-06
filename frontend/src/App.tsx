import { QueryClient, QueryClientProvider, useQueryClient } from "@tanstack/react-query";
import { CheckCircle2, SquareDashed } from "lucide-react";
import {
  type CSSProperties,
  type RefObject,
  useEffect,
  useEffectEvent,
  useMemo,
  useRef,
  useState,
} from "react";
import type {
  AtlasPlaceView,
  CategoryStatView,
  DeleteListRequest,
  ListFacetView,
  MergeListRequest,
  RegionDossierView,
  RegionLevel,
  RegionSummaryView,
  SearchResultView,
  VisitStateSnapshotView,
} from "./api/client";
import { AtlasFilterBar } from "./features/atlas/AtlasFilterBar";
import { AtlasHealthPill } from "./features/atlas/AtlasHealthPill";
import { type AtlasMapHandle, AtlasMapView, type MapViewport } from "./features/atlas/AtlasMapView";
import { AtlasOmnibox } from "./features/atlas/AtlasOmnibox";
import { BrandMarkButton } from "./features/atlas/BrandMarkButton";
import { CityFocusPill, type FocusedCity } from "./features/atlas/CityFocusPill";
import { ListAssignActionBar } from "./features/atlas/ListAssignActionBar";
import { filterableListFacets } from "./features/atlas/listFilters";
import { MapLegend } from "./features/atlas/MapLegend";
import {
  boundsOfPlaces,
  isFittableBounds,
  type MapOverlays,
  OVERLAY_OFFSET_STYLE,
  visiblePlacesInViewport,
  visibleUnvisitedPlaces,
} from "./features/atlas/mapGeometry";
import { PlaceDetailCard } from "./features/atlas/PlaceDetailCard";
import { PlaceSelectionDialog } from "./features/atlas/PlaceSelectionDialog";
import { RegionDossierDrawer } from "./features/atlas/RegionDossierDrawer";
import { TravelStatsPanel } from "./features/atlas/TravelStatsPanel";
import { UndoToast } from "./features/atlas/UndoToast";
import { useAtlasHealth } from "./features/atlas/useAtlasHealth";
import {
  regionDossierQuery,
  toFilterParams,
  useAtlasPlaces,
  useAtlasStats,
  useListActions,
  useRegionDossier,
  useRegionSummaries,
  useUpdateListPreference,
  useVisitActions,
  withCategoryState,
  withListsState,
  withNoteState,
  withVisitState,
} from "./features/atlas/useAtlasQueries";
import { useOmniboxSelection } from "./features/atlas/useOmniboxSelection";
import { clearAtlasFilters, hasActiveFilters, useAtlasViewState } from "./features/atlas/viewState";
import { ImportStatusBadge } from "./features/ingestion/ImportStatusBadge";
import { SyncImportsButton } from "./features/ingestion/SyncImportsButton";
import { useImportActions, useImportStatus } from "./features/ingestion/useLocalImport";

interface ToastState {
  message: string;
  snapshots: readonly VisitStateSnapshotView[];
}

interface ViewportBulkPillProps {
  count: number;
  disabled: boolean;
  onMarkVisible: () => void;
}

function ViewportBulkPill({ count, disabled, onMarkVisible }: ViewportBulkPillProps) {
  if (count === 0) {
    return null;
  }
  return (
    <div className="pointer-events-none fixed inset-x-0 bottom-5 z-10 flex justify-center px-4">
      <button
        type="button"
        data-testid="bulk-viewport-button"
        disabled={disabled}
        onClick={onMarkVisible}
        className="atlas-pill-solid pointer-events-auto border border-white/25 px-4 py-2 font-semibold shadow-lg"
      >
        <CheckCircle2 className="h-4 w-4" aria-hidden="true" />
        Mark {count} visible as visited
      </button>
    </div>
  );
}

interface BulkDialogState {
  id: number;
  title: string;
  subtitle?: string;
  places: AtlasPlaceView[];
}

const NO_PLACES: readonly AtlasPlaceView[] = Object.freeze([]);
const NO_REGIONS: readonly RegionSummaryView[] = Object.freeze([]);
const NO_IDS: readonly string[] = Object.freeze([]);
const NO_LIST_FACETS: readonly ListFacetView[] = Object.freeze([]);
const NO_CATEGORY_STATS: readonly CategoryStatView[] = Object.freeze([]);
const NO_SNAPSHOTS: readonly VisitStateSnapshotView[] = Object.freeze([]);
const VIEWPORT_BULK_MAX_PLACES = 200;
const DEFAULT_HEADER_OFFSET_PX = 148;
const MIN_HEADER_OFFSET_PX = 112;
const HEADER_BOTTOM_GAP_PX = 12;

function useMeasuredHeaderOffset(headerRef: RefObject<HTMLElement | null>): number {
  const [offset, setOffset] = useState(DEFAULT_HEADER_OFFSET_PX);
  useEffect(() => {
    const element = headerRef.current;
    if (!element) {
      return undefined;
    }
    const update = () => {
      const bottom = element.getBoundingClientRect().bottom;
      if (bottom > 0) {
        setOffset(Math.max(MIN_HEADER_OFFSET_PX, Math.ceil(bottom + HEADER_BOTTOM_GAP_PX)));
      }
    };
    update();
    if (typeof ResizeObserver === "undefined") {
      return undefined;
    }
    const observer = new ResizeObserver(update);
    observer.observe(element);
    window.addEventListener("resize", update);
    return () => {
      observer.disconnect();
      window.removeEventListener("resize", update);
    };
  }, [headerRef]);
  return offset;
}

function useListFacetsForFiltering(
  statsQuery: ReturnType<typeof useAtlasQueriesBundle>["statsQuery"],
  setViewState: ReturnType<typeof useAtlasViewState>[1],
): readonly ListFacetView[] {
  const listFacets = statsQuery.data?.lists ?? NO_LIST_FACETS;
  const statsLoaded = statsQuery.isSuccess;
  const filterableListNames = useMemo(
    () => new Set(filterableListFacets(listFacets).map((facet) => facet.listName)),
    [listFacets],
  );

  useEffect(() => {
    if (!statsLoaded) {
      return;
    }
    setViewState((previous) => {
      const kept = previous.lists.filter((listName) => filterableListNames.has(listName));
      return kept.length === previous.lists.length ? previous : { ...previous, lists: kept };
    });
  }, [filterableListNames, statsLoaded, setViewState]);

  return listFacets;
}

function withSelectedPlace(
  places: readonly AtlasPlaceView[],
  selectedPlace: AtlasPlaceView | null,
): readonly AtlasPlaceView[] {
  if (!selectedPlace || places.some((place) => place.id === selectedPlace.id)) {
    return places;
  }
  return [...places, selectedPlace];
}

function resolveSelectedCountryCode(
  regionLevel: string,
  regionCode: string,
  dossier: RegionDossierView | undefined,
): string {
  return regionLevel === "ADMIN1" ? (dossier?.region.countryCode ?? "") : regionCode;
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

interface AtlasHeaderChromeProps {
  headerRef: RefObject<HTMLElement | null>;
  health: ReturnType<typeof useAtlasHealth>;
  viewState: ReturnType<typeof useAtlasViewState>[0];
  mappedCount: number | undefined;
  areaSelectMode: boolean;
  isSyncPending: boolean;
  listFacets: readonly ListFacetView[];
  categoryStats: readonly CategoryStatView[];
  totalCount: number | undefined;
  isSavingPreferences: boolean;
  onViewStateChange: ReturnType<typeof useAtlasViewState>[1];
  onResetView: () => void;
  onToggleAreaSelect: () => void;
  onSyncImports: () => void;
  onSelectOmniboxResult: (result: SearchResultView) => void;
  onUpdatePreference: (
    request: Parameters<ReturnType<typeof useUpdateListPreference>["mutate"]>[0],
  ) => void;
  onMergeList: (request: MergeListRequest) => void;
  onDeleteList: (request: DeleteListRequest) => void;
  onClearFilters: () => void;
  onFitFiltered: () => void;
  onBulkEditFiltered: () => void;
}

function AtlasHeaderChrome({
  headerRef,
  health,
  viewState,
  mappedCount,
  areaSelectMode,
  isSyncPending,
  listFacets,
  categoryStats,
  totalCount,
  isSavingPreferences,
  onViewStateChange,
  onResetView,
  onToggleAreaSelect,
  onSyncImports,
  onSelectOmniboxResult,
  onUpdatePreference,
  onMergeList,
  onDeleteList,
  onClearFilters,
  onFitFiltered,
  onBulkEditFiltered,
}: AtlasHeaderChromeProps) {
  return (
    <header
      ref={headerRef}
      className="pointer-events-none fixed inset-x-0 top-3 z-30 flex flex-col items-center gap-1.5 px-4 sm:px-14"
    >
      <AtlasHealthPill
        health={health.data}
        isLoading={health.isLoading}
        isError={health.isError}
        projection={viewState.projection}
        onProjectionChange={(projection) =>
          onViewStateChange((previous) => ({ ...previous, projection }))
        }
        basemap={viewState.basemap}
        onBasemapChange={(basemap) => onViewStateChange((previous) => ({ ...previous, basemap }))}
        statsOpen={viewState.statsOpen}
        mappedCount={mappedCount}
        onToggleStats={() =>
          onViewStateChange((previous) => ({ ...previous, statsOpen: !previous.statsOpen }))
        }
        onResetView={onResetView}
        extraActions={
          <>
            <button
              type="button"
              data-testid="select-area-button"
              aria-pressed={areaSelectMode}
              onClick={onToggleAreaSelect}
              className="atlas-pill aria-pressed:bg-atlas-accent-soft aria-pressed:text-atlas-accent"
            >
              <SquareDashed className="h-3.5 w-3.5" aria-hidden="true" />
              Select area
            </button>
            <SyncImportsButton isPending={isSyncPending} onClick={onSyncImports} />
          </>
        }
      />

      <div className="pointer-events-auto relative z-40 flex w-full justify-center">
        <AtlasOmnibox onSelectResult={onSelectOmniboxResult} />
      </div>

      <AtlasFilterBar
        viewState={viewState}
        lists={listFacets}
        categoryStats={categoryStats}
        totalCount={totalCount}
        isSavingPreferences={isSavingPreferences}
        onChange={onViewStateChange}
        onUpdatePreference={onUpdatePreference}
        onMergeList={onMergeList}
        onDeleteList={onDeleteList}
        onClear={onClearFilters}
        onFitFiltered={onFitFiltered}
        onBulkEditFiltered={onBulkEditFiltered}
      />
    </header>
  );
}

interface FocusDetailOverlayProps {
  selectedPlace: AtlasPlaceView | null;
  focusedCity: FocusedCity | null;
  visiblePinCount: number;
  listFacets: readonly ListFacetView[];
  statsOpen: boolean;
  visits: ReturnType<typeof useVisitActions>;
  listActions: ReturnType<typeof useListActions>;
  onClosePlace: () => void;
  onUpdatePlace: <T>(
    updater: (place: AtlasPlaceView, result: T) => AtlasPlaceView,
  ) => (result: T) => void;
  onOpenCountry: (countryCode: string) => void;
  onCloseCity: () => void;
}

function FocusDetailOverlay({
  selectedPlace,
  focusedCity,
  visiblePinCount,
  listFacets,
  statsOpen,
  visits,
  listActions,
  onClosePlace,
  onUpdatePlace,
  onOpenCountry,
  onCloseCity,
}: FocusDetailOverlayProps) {
  if (selectedPlace) {
    return (
      <PlaceDetailCard
        key={`${selectedPlace.id}:${selectedPlace.personalNote ?? ""}`}
        place={selectedPlace}
        lists={listFacets}
        isMutating={visits.isMutating || listActions.isMutating}
        offsetForStats={statsOpen}
        onClose={onClosePlace}
        onUpdateVisitStatus={(place, status) =>
          visits.updatePlace(place, status, onUpdatePlace(withVisitState))
        }
        onUpdateCategory={(place, nextCategory) =>
          visits.updateCategory(place, nextCategory, onUpdatePlace(withCategoryState))
        }
        onUpdateNote={(place, personalNote) =>
          visits.updateNote(place, personalNote, onUpdatePlace(withNoteState))
        }
        onUpdateLists={(place, nextLists) =>
          listActions.updatePlaceLists(place, nextLists, onUpdatePlace(withListsState))
        }
        onDeletePlace={(place) => visits.deletePlace(place, onClosePlace)}
      />
    );
  }
  if (!focusedCity) {
    return null;
  }
  return (
    <CityFocusPill
      city={focusedCity}
      visiblePinCount={visiblePinCount}
      offsetForStats={statsOpen}
      onOpenCountry={onOpenCountry}
      onClose={onCloseCity}
    />
  );
}

interface BulkActionsOverlayProps {
  unvisitedPlaces: AtlasPlaceView[];
  bulkDialog: BulkDialogState | null;
  toast: ToastState | null;
  listFacets: readonly ListFacetView[];
  defaultSourceList: string;
  visits: ReturnType<typeof useVisitActions>;
  listActions: ReturnType<typeof useListActions>;
  onOpenBulkDialog: (dialog: Omit<BulkDialogState, "id">) => void;
  onCloseBulkDialog: () => void;
  onDismissToast: () => void;
}

function BulkActionsOverlay({
  unvisitedPlaces,
  bulkDialog,
  toast,
  listFacets,
  defaultSourceList,
  visits,
  listActions,
  onOpenBulkDialog,
  onCloseBulkDialog,
  onDismissToast,
}: BulkActionsOverlayProps) {
  const viewportBulkCount =
    unvisitedPlaces.length > 0 && unvisitedPlaces.length <= VIEWPORT_BULK_MAX_PLACES
      ? unvisitedPlaces.length
      : 0;
  return (
    <>
      <ViewportBulkPill
        count={viewportBulkCount}
        disabled={visits.isMutating}
        onMarkVisible={() =>
          onOpenBulkDialog({ title: "Mark visible places as visited", places: unvisitedPlaces })
        }
      />

      {bulkDialog && (
        <PlaceSelectionDialog
          key={bulkDialog.id}
          title={bulkDialog.title}
          subtitle={bulkDialog.subtitle}
          places={bulkDialog.places}
          isSubmitting={visits.isBulkUpdating || listActions.isBulkAssigning}
          onClose={onCloseBulkDialog}
          onMarkVisited={(ids) => visits.updatePlaces(ids, "VISITED", onCloseBulkDialog)}
          onMarkUnvisited={(ids) => visits.updatePlaces(ids, "UNVISITED", onCloseBulkDialog)}
          secondaryActions={(selectedPlaceIds) => (
            <ListAssignActionBar
              selectedPlaceIds={selectedPlaceIds}
              lists={listFacets}
              defaultSourceList={defaultSourceList}
              isSubmitting={visits.isBulkUpdating || listActions.isBulkAssigning}
              onAssign={(request) => listActions.bulkAssign(request, onCloseBulkDialog)}
            />
          )}
        />
      )}

      {toast && (
        <UndoToast
          message={toast.message}
          canUndo={toast.snapshots.length > 0}
          isRestoring={visits.isRestoring}
          onUndo={() => visits.undo(toast.snapshots, onDismissToast)}
          onDismiss={onDismissToast}
        />
      )}
    </>
  );
}

interface SidePanelsOverlayProps {
  statsOpen: boolean;
  dossierOpen: boolean;
  statsQuery: ReturnType<typeof useAtlasStats>;
  importStatus: ReturnType<typeof useImportStatus>["data"];
  dossierQuery: ReturnType<typeof useRegionDossier>;
  visits: ReturnType<typeof useVisitActions>;
  activeFilterCount: number | undefined;
  onCloseStats: () => void;
  onFilterCategory: (categories: readonly AtlasPlaceView["category"][]) => void;
  onClearFilters: () => void;
  onResetView: () => void;
  onCloseRegion: () => void;
  onSelectRegion: (level: RegionLevel, code: string) => void;
  onSelectPlace: (place: AtlasPlaceView) => void;
  onOpenBulkVisit: (places: AtlasPlaceView[], title: string) => void;
}

function SidePanelsOverlay({
  statsOpen,
  dossierOpen,
  statsQuery,
  importStatus,
  dossierQuery,
  visits,
  activeFilterCount,
  onCloseStats,
  onFilterCategory,
  onClearFilters,
  onResetView,
  onCloseRegion,
  onSelectRegion,
  onSelectPlace,
  onOpenBulkVisit,
}: SidePanelsOverlayProps) {
  return (
    <>
      {statsOpen && (
        <TravelStatsPanel
          stats={statsQuery.data}
          isLoading={statsQuery.isLoading}
          isError={statsQuery.isError}
          onClose={onCloseStats}
          onFilterCategory={onFilterCategory}
          onSelectCountry={(countryCode) => onSelectRegion("COUNTRY", countryCode)}
          importSlot={
            <ImportStatusBadge
              mappedCount={statsQuery.data?.totalMappedPlaces ?? 0}
              status={importStatus}
            />
          }
        />
      )}

      {dossierOpen && (
        <RegionDossierDrawer
          dossier={dossierQuery.data}
          isLoading={dossierQuery.isLoading}
          isError={dossierQuery.isError}
          isMutating={visits.isMutating}
          activeFilterCount={activeFilterCount}
          onClearFilters={onClearFilters}
          onResetView={onResetView}
          onClose={onCloseRegion}
          onSelectRegion={onSelectRegion}
          onSelectPlace={onSelectPlace}
          onToggleVisitStatus={visits.updatePlace}
          onOpenBulkVisit={onOpenBulkVisit}
        />
      )}
    </>
  );
}

function replaceListFilter(
  state: ReturnType<typeof useAtlasViewState>[0],
  source: string,
  target: string,
) {
  if (!state.lists.includes(source)) {
    return state;
  }
  return {
    ...state,
    lists: [...new Set(state.lists.map((name) => (name === source ? target : name)))],
  };
}

function removeListFilter(state: ReturnType<typeof useAtlasViewState>[0], listName: string) {
  if (!state.lists.includes(listName)) {
    return state;
  }
  return { ...state, lists: state.lists.filter((name) => name !== listName) };
}

function useAtlasQueriesBundle(viewState: ReturnType<typeof useAtlasViewState>[0]) {
  const filterParams = useMemo(() => toFilterParams(viewState), [viewState]);
  const healthQuery = useAtlasHealth();
  const placesQuery = useAtlasPlaces(filterParams);
  const statsQuery = useAtlasStats();
  const countrySummariesQuery = useRegionSummaries("COUNTRY", undefined, filterParams);
  const dossierQuery = useRegionDossier(viewState.regionLevel, viewState.regionCode);
  const selectedCountryCode = resolveSelectedCountryCode(
    viewState.regionLevel,
    viewState.regionCode,
    dossierQuery.data,
  );
  const admin1SummariesQuery = useRegionSummaries(
    "ADMIN1",
    selectedCountryCode,
    filterParams,
    selectedCountryCode.length > 0,
  );
  const importStatusQuery = useImportStatus();
  return {
    healthQuery,
    placesQuery,
    statsQuery,
    countrySummariesQuery,
    dossierQuery,
    selectedCountryCode,
    admin1SummariesQuery,
    importStatusQuery,
  };
}

function AtlasShell() {
  const queryClient = useQueryClient();
  const mapRef = useRef<AtlasMapHandle>(null);
  const headerRef = useRef<HTMLElement | null>(null);
  const headerOffset = useMeasuredHeaderOffset(headerRef);
  const [viewState, setViewState, offlineBasemap] = useAtlasViewState();
  const [selection, setSelection] = useState<AtlasPlaceView | null>(null);
  const [pendingPlaceId, setPendingPlaceId] = useState<string | null>(null);
  const [focusedCity, setFocusedCity] = useState<FocusedCity | null>(null);
  const [viewport, setViewport] = useState<MapViewport | null>(null);
  const [areaSelectMode, setAreaSelectMode] = useState(false);
  const [bulkDialog, setBulkDialog] = useState<BulkDialogState | null>(null);
  const [toast, setToast] = useState<ToastState | null>(null);

  const notify = (message: string, snapshots = NO_SNAPSHOTS) => setToast({ message, snapshots });
  const {
    healthQuery,
    placesQuery,
    statsQuery,
    countrySummariesQuery,
    dossierQuery,
    selectedCountryCode,
    admin1SummariesQuery,
    importStatusQuery,
  } = useAtlasQueriesBundle(viewState);
  const imports = useImportActions(notify);
  const visits = useVisitActions(notify);
  const listActions = useListActions(notify);
  const preferences = useUpdateListPreference();
  const listFacets = useListFacetsForFiltering(statsQuery, setViewState);
  const places = placesQuery.data?.places ?? NO_PLACES;
  const dossierPlaces = dossierQuery.data?.places ?? NO_PLACES;
  const activePlaceId = selection?.id ?? pendingPlaceId;
  const selectedPlace = useMemo(() => {
    if (!activePlaceId) {
      return null;
    }
    const isSelected = (place: AtlasPlaceView) => place.id === activePlaceId;
    return places.find(isSelected) ?? dossierPlaces.find(isSelected) ?? selection;
  }, [places, dossierPlaces, selection, activePlaceId]);
  const mapPlaces = useMemo(
    () => withSelectedPlace(places, selectedPlace),
    [places, selectedPlace],
  );
  const visiblePinCount = visiblePlacesInViewport(places, viewport).length;
  const unvisitedPlaces = visibleUnvisitedPlaces(places, viewport);
  const highlightedPlaceIds = useMemo(
    () => bulkDialog?.places.map((place) => place.id) ?? NO_IDS,
    [bulkDialog],
  );
  const dossierOpen = viewState.regionLevel !== "" && viewState.regionCode.length > 0;
  const overlayStyle = useMemo(
    () =>
      ({
        ...OVERLAY_OFFSET_STYLE,
        "--atlas-header-offset": `${headerOffset}px`,
      }) as CSSProperties,
    [headerOffset],
  );

  const openBulkDialog = (dialog: Omit<BulkDialogState, "id">) =>
    setBulkDialog((previous) => ({ ...dialog, id: (previous?.id ?? 0) + 1 }));

  const updateSelectedPlace =
    <T,>(updater: (place: AtlasPlaceView, result: T) => AtlasPlaceView) =>
    (result: T) =>
      setSelection((previous) => {
        const base = previous ?? selectedPlace;
        return base ? updater(base, result) : previous;
      });

  const mapOverlays = (overrides: Partial<MapOverlays> = {}): MapOverlays => ({
    statsOpen: viewState.statsOpen,
    dossierOpen,
    placeDetailOpen: selectedPlace !== null,
    topPadding: headerOffset,
    ...overrides,
  });

  const focusPlace = (place: AtlasPlaceView) => {
    setFocusedCity(null);
    setPendingPlaceId(null);
    setSelection(place);
    mapRef.current?.flyTo(place, mapOverlays({ placeDetailOpen: true }));
  };

  const closeRegion = () =>
    setViewState((previous) => ({ ...previous, regionLevel: "", regionCode: "" }));

  const focusCity = (city: FocusedCity, targetZoom: number) => {
    setSelection(null);
    setPendingPlaceId(null);
    closeRegion();
    setFocusedCity(city);
    mapRef.current?.flyTo(
      { lng: city.lng, lat: city.lat },
      mapOverlays({ dossierOpen: false, placeDetailOpen: false }),
      targetZoom,
    );
  };

  const revealHiddenPlace = (result: SearchResultView) => {
    setFocusedCity(null);
    setSelection(null);
    setPendingPlaceId(result.id);
    if (hasActiveFilters(viewState)) {
      setViewState((previous) => clearAtlasFilters(previous));
      notify(`Cleared filters to show ${result.label}`);
    }
    mapRef.current?.flyTo(
      { lng: result.lng, lat: result.lat },
      mapOverlays({ placeDetailOpen: true }),
      result.zoom,
    );
  };

  const fitRegion = (level: RegionLevel, code: string) => {
    queryClient.fetchQuery(regionDossierQuery(level, code)).then(
      ({ region }) =>
        mapRef.current?.fitBounds(
          region,
          mapOverlays({ dossierOpen: true, placeDetailOpen: false }),
        ),
      () => undefined,
    );
  };

  const fitInitialRegion = useEffectEvent(() => {
    if (viewState.regionLevel !== "") {
      fitRegion(viewState.regionLevel, viewState.regionCode);
    }
  });
  useEffect(() => fitInitialRegion(), []);

  const resetView = () => {
    setSelection(null);
    setPendingPlaceId(null);
    setFocusedCity(null);
    setAreaSelectMode(false);
    closeRegion();
    mapRef.current?.resetView();
  };

  const selectRegion = (level: RegionLevel, code: string) => {
    setSelection(null);
    setPendingPlaceId(null);
    setFocusedCity(null);
    setViewState((previous) => ({ ...previous, regionLevel: level, regionCode: code }));
    fitRegion(level, code);
  };

  const selectOmniboxResult = useOmniboxSelection({
    places: mapPlaces,
    onSelectRegion: selectRegion,
    onFocusPlace: focusPlace,
    onFocusCity: focusCity,
    onRevealHiddenPlace: revealHiddenPlace,
  });

  const selectPlaceById = (placeId: string) => {
    const place = mapPlaces.find((candidate) => candidate.id === placeId);
    if (place) {
      focusPlace(place);
    }
  };

  const fitFilteredPlaces = () => {
    setFocusedCity(null);
    fitPlacesOnMap(mapRef.current, places, mapOverlays());
  };

  const clearFilters = () => setViewState((previous) => clearAtlasFilters(previous));
  const closeBulkDialog = () => setBulkDialog(null);

  return (
    <main className="relative h-full w-full" style={overlayStyle}>
      <AtlasMapView
        ref={mapRef}
        projection={viewState.projection}
        basemap={offlineBasemap ? "offline" : viewState.basemap}
        places={mapPlaces}
        focusedCity={focusedCity}
        countrySummaries={countrySummariesQuery.data ?? NO_REGIONS}
        admin1Summaries={admin1SummariesQuery.data ?? NO_REGIONS}
        selectedCountryCode={selectedCountryCode}
        selectedRegionLevel={viewState.regionLevel}
        selectedRegionCode={viewState.regionCode}
        selectedPlaceId={selectedPlace?.id ?? null}
        highlightedPlaceIds={highlightedPlaceIds}
        areaSelectMode={areaSelectMode}
        colorBy={viewState.colorBy}
        lists={listFacets}
        onSelectPlace={selectPlaceById}
        onSelectRegion={selectRegion}
        onViewportChange={setViewport}
        onSelectAreaPlaces={(matched) => {
          setAreaSelectMode(false);
          openBulkDialog({
            title: `Selected area (${matched.length} place${matched.length === 1 ? "" : "s"})`,
            subtitle: "Review places inside the drawn area.",
            places: matched,
          });
        }}
      />

      <BrandMarkButton onResetView={resetView} />

      <AtlasHeaderChrome
        headerRef={headerRef}
        health={healthQuery}
        viewState={viewState}
        mappedCount={statsQuery.data?.totalMappedPlaces}
        areaSelectMode={areaSelectMode}
        isSyncPending={imports.localImport.isPending}
        listFacets={listFacets}
        categoryStats={statsQuery.data?.categories ?? NO_CATEGORY_STATS}
        totalCount={placesQuery.data?.totalCount}
        isSavingPreferences={preferences.isPending || listActions.isManagingLists}
        onViewStateChange={setViewState}
        onResetView={resetView}
        onToggleAreaSelect={() => setAreaSelectMode((previous) => !previous)}
        onSyncImports={() => imports.localImport.mutate()}
        onSelectOmniboxResult={selectOmniboxResult}
        onUpdatePreference={(request) => preferences.mutate(request)}
        onMergeList={(request) =>
          listActions.mergeList(request, () =>
            setViewState((previous) =>
              replaceListFilter(previous, request.sourceListName, request.targetListName),
            ),
          )
        }
        onDeleteList={(request) =>
          listActions.deleteList(request, () => {
            if (request.mode === "DELETE_PLACES") {
              setSelection(null);
              setPendingPlaceId(null);
            }
            setViewState((previous) => removeListFilter(previous, request.listName));
          })
        }
        onClearFilters={clearFilters}
        onFitFiltered={fitFilteredPlaces}
        onBulkEditFiltered={() =>
          openBulkDialog({
            title: `Filtered places (${places.length})`,
            subtitle: "Update visit status or move matching places to a list.",
            places: [...places],
          })
        }
      />

      <SidePanelsOverlay
        statsOpen={viewState.statsOpen}
        dossierOpen={dossierOpen}
        statsQuery={statsQuery}
        importStatus={importStatusQuery.data}
        dossierQuery={dossierQuery}
        visits={visits}
        activeFilterCount={hasActiveFilters(viewState) ? places.length : undefined}
        onCloseStats={() => setViewState((previous) => ({ ...previous, statsOpen: false }))}
        onFilterCategory={(categories) => setViewState((prev) => ({ ...prev, categories }))}
        onClearFilters={clearFilters}
        onResetView={resetView}
        onCloseRegion={closeRegion}
        onSelectRegion={selectRegion}
        onSelectPlace={focusPlace}
        onOpenBulkVisit={(targetPlaces, title) => openBulkDialog({ title, places: targetPlaces })}
      />

      <FocusDetailOverlay
        selectedPlace={selectedPlace}
        focusedCity={focusedCity}
        visiblePinCount={visiblePinCount}
        listFacets={listFacets}
        statsOpen={viewState.statsOpen}
        visits={visits}
        listActions={listActions}
        onClosePlace={() => {
          setSelection(null);
          setPendingPlaceId(null);
        }}
        onUpdatePlace={updateSelectedPlace}
        onOpenCountry={(countryCode) => selectRegion("COUNTRY", countryCode)}
        onCloseCity={() => setFocusedCity(null)}
      />

      <MapLegend dossierOpen={dossierOpen} colorBy={viewState.colorBy} lists={listFacets} />

      <BulkActionsOverlay
        unvisitedPlaces={unvisitedPlaces}
        bulkDialog={bulkDialog}
        toast={toast}
        listFacets={listFacets}
        defaultSourceList={viewState.lists[0] ?? ""}
        visits={visits}
        listActions={listActions}
        onOpenBulkDialog={openBulkDialog}
        onCloseBulkDialog={closeBulkDialog}
        onDismissToast={() => setToast(null)}
      />
    </main>
  );
}

export function App() {
  const [queryClient] = useState(() => new QueryClient());

  return (
    <QueryClientProvider client={queryClient}>
      <AtlasShell />
    </QueryClientProvider>
  );
}
