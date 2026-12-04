import { QueryClient, QueryClientProvider, useQueryClient } from "@tanstack/react-query";
import { CheckCircle2, SquareDashed } from "lucide-react";
import { useEffect, useEffectEvent, useMemo, useRef, useState } from "react";
import type {
  AtlasPlaceView,
  CategoryStatView,
  ListFacetView,
  RegionDossierView,
  RegionLevel,
  RegionSummaryView,
  VisitStateSnapshotView,
} from "./api/client";
import { AtlasFilterBar } from "./features/atlas/AtlasFilterBar";
import { AtlasHealthPill } from "./features/atlas/AtlasHealthPill";
import { type AtlasMapHandle, AtlasMapView, type MapViewport } from "./features/atlas/AtlasMapView";
import { AtlasOmnibox } from "./features/atlas/AtlasOmnibox";
import { BrandMarkButton } from "./features/atlas/BrandMarkButton";
import { ListAssignActionBar } from "./features/atlas/ListAssignActionBar";
import { MapLegend } from "./features/atlas/MapLegend";
import { OVERLAY_OFFSET_STYLE, visibleUnvisitedPlaces } from "./features/atlas/mapGeometry";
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

function AtlasShell() {
  const queryClient = useQueryClient();
  const mapRef = useRef<AtlasMapHandle>(null);
  const [viewState, setViewState, offlineBasemap] = useAtlasViewState();
  const [selection, setSelection] = useState<AtlasPlaceView | null>(null);
  const [viewport, setViewport] = useState<MapViewport | null>(null);
  const [areaSelectMode, setAreaSelectMode] = useState(false);
  const [bulkDialog, setBulkDialog] = useState<BulkDialogState | null>(null);
  const [toast, setToast] = useState<ToastState | null>(null);

  const notify = (message: string, snapshots = NO_SNAPSHOTS) => setToast({ message, snapshots });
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
  const imports = useImportActions(notify);
  const visits = useVisitActions(notify);
  const listActions = useListActions(notify);
  const preferences = useUpdateListPreference();
  const listFacets = statsQuery.data?.lists ?? NO_LIST_FACETS;

  const places = placesQuery.data?.places ?? NO_PLACES;
  const dossierPlaces = dossierQuery.data?.places ?? NO_PLACES;
  const selectedPlace = useMemo(() => {
    const isSelected = (place: AtlasPlaceView) => place.id === selection?.id;
    return places.find(isSelected) ?? dossierPlaces.find(isSelected) ?? selection;
  }, [places, dossierPlaces, selection]);
  const mapPlaces = useMemo(
    () => withSelectedPlace(places, selectedPlace),
    [places, selectedPlace],
  );
  const unvisitedPlaces = visibleUnvisitedPlaces(places, viewport);
  const highlightedPlaceIds = useMemo(
    () => bulkDialog?.places.map((place) => place.id) ?? NO_IDS,
    [bulkDialog],
  );
  const dossierOpen = viewState.regionLevel !== "" && viewState.regionCode.length > 0;

  const openBulkDialog = (dialog: Omit<BulkDialogState, "id">) =>
    setBulkDialog((previous) => ({ ...dialog, id: (previous?.id ?? 0) + 1 }));

  const updateSelectedPlace =
    <T,>(updater: (place: AtlasPlaceView, result: T) => AtlasPlaceView) =>
    (result: T) =>
      setSelection((previous) => (previous ? updater(previous, result) : previous));

  const focusPlace = (place: AtlasPlaceView) => {
    setSelection(place);
    mapRef.current?.flyTo(place, {
      statsOpen: viewState.statsOpen,
      dossierOpen,
      placeDetailOpen: true,
    });
  };

  const fitRegion = (level: RegionLevel, code: string) => {
    queryClient.fetchQuery(regionDossierQuery(level, code)).then(
      ({ region }) =>
        mapRef.current?.fitBounds(region, {
          statsOpen: viewState.statsOpen,
          dossierOpen: true,
          placeDetailOpen: false,
        }),
      () => undefined,
    );
  };

  const fitInitialRegion = useEffectEvent(() => {
    if (viewState.regionLevel !== "") {
      fitRegion(viewState.regionLevel, viewState.regionCode);
    }
  });
  useEffect(() => fitInitialRegion(), []);

  const closeRegion = () =>
    setViewState((previous) => ({ ...previous, regionLevel: "", regionCode: "" }));

  const resetView = () => {
    setSelection(null);
    setAreaSelectMode(false);
    closeRegion();
    mapRef.current?.resetView();
  };

  const selectRegion = (level: RegionLevel, code: string) => {
    setSelection(null);
    setViewState((previous) => ({ ...previous, regionLevel: level, regionCode: code }));
    fitRegion(level, code);
  };

  const selectOmniboxResult = useOmniboxSelection({
    mapRef,
    statsOpen: viewState.statsOpen,
    dossierOpen,
    places: mapPlaces,
    onSelectRegion: selectRegion,
    onFocusPlace: focusPlace,
  });

  const selectPlaceById = (placeId: string) => {
    const place = mapPlaces.find((candidate) => candidate.id === placeId);
    if (place) {
      focusPlace(place);
    }
  };

  const clearFilters = () => setViewState((previous) => clearAtlasFilters(previous));
  const closeBulkDialog = () => setBulkDialog(null);

  return (
    <main className="relative h-full w-full" style={OVERLAY_OFFSET_STYLE}>
      <AtlasMapView
        ref={mapRef}
        projection={viewState.projection}
        basemap={offlineBasemap ? "offline" : viewState.basemap}
        places={mapPlaces}
        countrySummaries={countrySummariesQuery.data ?? NO_REGIONS}
        admin1Summaries={admin1SummariesQuery.data ?? NO_REGIONS}
        selectedCountryCode={selectedCountryCode}
        selectedRegionLevel={viewState.regionLevel}
        selectedRegionCode={viewState.regionCode}
        selectedPlaceId={selection?.id ?? null}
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

      <header className="pointer-events-none fixed inset-x-0 top-3 z-30 flex flex-col items-center gap-2 px-4 sm:px-16">
        <AtlasHealthPill
          health={healthQuery.data}
          isLoading={healthQuery.isLoading}
          isError={healthQuery.isError}
          projection={viewState.projection}
          onProjectionChange={(projection) =>
            setViewState((previous) => ({ ...previous, projection }))
          }
          basemap={viewState.basemap}
          onBasemapChange={(basemap) => setViewState((previous) => ({ ...previous, basemap }))}
          statsOpen={viewState.statsOpen}
          mappedCount={statsQuery.data?.totalMappedPlaces}
          onToggleStats={() =>
            setViewState((previous) => ({ ...previous, statsOpen: !previous.statsOpen }))
          }
          onResetView={resetView}
          extraActions={
            <>
              <button
                type="button"
                data-testid="select-area-button"
                aria-pressed={areaSelectMode}
                onClick={() => setAreaSelectMode((previous) => !previous)}
                className="atlas-pill aria-pressed:bg-atlas-accent-soft aria-pressed:text-atlas-accent"
              >
                <SquareDashed className="h-3.5 w-3.5" aria-hidden="true" />
                Select area
              </button>
              <SyncImportsButton
                isPending={imports.localImport.isPending}
                onClick={() => imports.localImport.mutate()}
              />
            </>
          }
        />

        <div className="pointer-events-auto flex w-full justify-center">
          <AtlasOmnibox onSelectResult={selectOmniboxResult} />
        </div>

        <AtlasFilterBar
          viewState={viewState}
          lists={listFacets}
          categoryStats={statsQuery.data?.categories ?? NO_CATEGORY_STATS}
          totalCount={placesQuery.data?.totalCount}
          isSavingPreferences={preferences.isPending}
          onChange={setViewState}
          onUpdatePreference={(request) => preferences.mutate(request)}
          onClear={clearFilters}
        />
      </header>

      {viewState.statsOpen && (
        <TravelStatsPanel
          stats={statsQuery.data}
          isLoading={statsQuery.isLoading}
          isError={statsQuery.isError}
          onClose={() => setViewState((previous) => ({ ...previous, statsOpen: false }))}
          onFilterCategory={(categories) => setViewState((prev) => ({ ...prev, categories }))}
          importSlot={
            <ImportStatusBadge
              mappedCount={statsQuery.data?.totalMappedPlaces ?? 0}
              status={importStatusQuery.data}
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
          activeFilterCount={hasActiveFilters(viewState) ? places.length : undefined}
          onClearFilters={clearFilters}
          onResetView={resetView}
          onClose={closeRegion}
          onSelectRegion={selectRegion}
          onSelectPlace={focusPlace}
          onToggleVisitStatus={visits.updatePlace}
          onOpenBulkVisit={(targetPlaces, title) => openBulkDialog({ title, places: targetPlaces })}
        />
      )}

      {selectedPlace && (
        <PlaceDetailCard
          key={`${selectedPlace.id}:${selectedPlace.personalNote ?? ""}`}
          place={selectedPlace}
          lists={listFacets}
          isMutating={visits.isMutating || listActions.isMutating}
          offsetForStats={viewState.statsOpen}
          onClose={() => setSelection(null)}
          onUpdateVisitStatus={(place, status) =>
            visits.updatePlace(place, status, updateSelectedPlace(withVisitState))
          }
          onUpdateCategory={(place, nextCategory) =>
            visits.updateCategory(place, nextCategory, updateSelectedPlace(withCategoryState))
          }
          onUpdateNote={(place, personalNote) =>
            visits.updateNote(place, personalNote, updateSelectedPlace(withNoteState))
          }
          onUpdateLists={(place, nextLists) =>
            listActions.updatePlaceLists(place, nextLists, updateSelectedPlace(withListsState))
          }
        />
      )}

      <MapLegend dossierOpen={dossierOpen} colorBy={viewState.colorBy} lists={listFacets} />

      <ViewportBulkPill
        count={
          unvisitedPlaces.length > 0 && unvisitedPlaces.length <= VIEWPORT_BULK_MAX_PLACES
            ? unvisitedPlaces.length
            : 0
        }
        disabled={visits.isMutating}
        onMarkVisible={() =>
          openBulkDialog({ title: "Mark visible places as visited", places: unvisitedPlaces })
        }
      />

      {bulkDialog && (
        <PlaceSelectionDialog
          key={bulkDialog.id}
          title={bulkDialog.title}
          subtitle={bulkDialog.subtitle}
          places={bulkDialog.places}
          isSubmitting={visits.isBulkUpdating || listActions.isBulkAssigning}
          onClose={closeBulkDialog}
          onMarkVisited={(ids) => visits.updatePlaces(ids, "VISITED", closeBulkDialog)}
          onMarkUnvisited={(ids) => visits.updatePlaces(ids, "UNVISITED", closeBulkDialog)}
          secondaryActions={(selectedPlaceIds) => (
            <ListAssignActionBar
              selectedPlaceIds={selectedPlaceIds}
              lists={listFacets}
              defaultSourceList={viewState.lists[0] ?? ""}
              isSubmitting={visits.isBulkUpdating || listActions.isBulkAssigning}
              onAssign={(request) => listActions.bulkAssign(request, closeBulkDialog)}
            />
          )}
        />
      )}

      {toast && (
        <UndoToast
          message={toast.message}
          canUndo={toast.snapshots.length > 0}
          isRestoring={visits.isRestoring}
          onUndo={() => visits.undo(toast.snapshots, () => setToast(null))}
          onDismiss={() => setToast(null)}
        />
      )}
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
