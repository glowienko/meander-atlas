import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { CheckCircle2, SquareDashed } from "lucide-react";
import { type CSSProperties, type RefObject, useEffect, useMemo, useRef, useState } from "react";
import type {
  AtlasPlaceView,
  CategoryStatView,
  ListFacetView,
  RegionDossierView,
  RegionSummaryView,
} from "./api/client";
import { ListAssignActionBar } from "./features/atlas/lists/ListAssignActionBar";
import { filterableListFacets } from "./features/atlas/lists/listFilters";
import {
  type AtlasMapHandle,
  AtlasMapView,
  type MapViewport,
} from "./features/atlas/map/AtlasMapView";
import { MapLegend } from "./features/atlas/map/MapLegend";
import {
  OVERLAY_OFFSET_STYLE,
  visiblePlacesInViewport,
  visibleUnvisitedPlaces,
} from "./features/atlas/map/mapGeometry";
import { AtlasFilterBar } from "./features/atlas/panels/AtlasFilterBar";
import { AtlasHealthPill } from "./features/atlas/panels/AtlasHealthPill";
import { BrandMarkButton } from "./features/atlas/panels/BrandMarkButton";
import { CityFocusPill } from "./features/atlas/panels/CityFocusPill";
import { PlaceDetailCard } from "./features/atlas/panels/PlaceDetailCard";
import { PlaceSelectionDialog } from "./features/atlas/panels/PlaceSelectionDialog";
import { RegionDossierDrawer } from "./features/atlas/panels/RegionDossierDrawer";
import { TravelStatsPanel } from "./features/atlas/panels/TravelStatsPanel";
import { UndoToast } from "./features/atlas/panels/UndoToast";
import { AtlasOmnibox } from "./features/atlas/search/AtlasOmnibox";
import {
  toFilterParams,
  useAtlasHealth,
  useAtlasMutations,
  useAtlasPlaces,
  useAtlasStats,
  useRegionDossier,
  useRegionSummaries,
  withCategoryState,
  withListsState,
  withNoteState,
  withVisitState,
} from "./features/atlas/state/useAtlasQueries";
import { useAtlasWorkspace } from "./features/atlas/state/useAtlasWorkspace";
import {
  hasActiveFilters,
  removeListFilter,
  replaceListFilter,
  useAtlasViewState,
} from "./features/atlas/state/viewState";
import { ImportStatusBadge } from "./features/ingestion/ImportStatusBadge";
import { SyncImportsButton } from "./features/ingestion/SyncImportsButton";
import { useImportActions, useImportStatus } from "./features/ingestion/useLocalImport";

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

const NO_PLACES: readonly AtlasPlaceView[] = Object.freeze([]);
const NO_REGIONS: readonly RegionSummaryView[] = Object.freeze([]);
const NO_IDS: readonly string[] = Object.freeze([]);
const NO_LIST_FACETS: readonly ListFacetView[] = Object.freeze([]);
const NO_CATEGORY_STATS: readonly CategoryStatView[] = Object.freeze([]);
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

function resolveSelectedCountryCode(
  regionLevel: string,
  regionCode: string,
  dossier: RegionDossierView | undefined,
): string {
  return regionLevel === "ADMIN1" ? (dossier?.region.countryCode ?? "") : regionCode;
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

type AtlasWorkspace = ReturnType<typeof useAtlasWorkspace>;

interface AtlasTopBarProps {
  headerRef: RefObject<HTMLElement | null>;
  workspace: AtlasWorkspace;
  health: ReturnType<typeof useAtlasHealth>;
  statsQuery: ReturnType<typeof useAtlasStats>;
  totalCount: number | undefined;
  listFacets: readonly ListFacetView[];
  categoryStats: readonly CategoryStatView[];
  imports: ReturnType<typeof useImportActions>;
  mutations: ReturnType<typeof useAtlasMutations>;
}

function AtlasTopBar({
  headerRef,
  workspace,
  health,
  statsQuery,
  totalCount,
  listFacets,
  categoryStats,
  imports,
  mutations,
}: AtlasTopBarProps) {
  const { viewState, setViewState } = workspace;
  const demoMode = import.meta.env.VITE_DEMO_MODE === "true";
  return (
    <header
      ref={headerRef}
      className="pointer-events-none fixed inset-x-0 top-3 z-30 flex flex-col items-center gap-1.5 px-4 sm:px-14"
    >
      <AtlasHealthPill
        health={health.data}
        isLoading={health.isLoading}
        isError={health.isError}
        demoMode={demoMode}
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
        onResetView={workspace.resetView}
        extraActions={
          <>
            <button
              type="button"
              data-testid="select-area-button"
              aria-pressed={workspace.areaSelectMode}
              onClick={workspace.toggleAreaSelect}
              className="atlas-pill aria-pressed:bg-atlas-accent-soft aria-pressed:text-atlas-accent"
            >
              <SquareDashed className="h-3.5 w-3.5" aria-hidden="true" />
              Select area
            </button>
            {!demoMode && (
              <SyncImportsButton
                isPending={imports.localImport.isPending}
                onClick={() => imports.localImport.mutate()}
              />
            )}
          </>
        }
      />

      <div className="pointer-events-auto relative z-40 flex w-full justify-center">
        <AtlasOmnibox onSelectResult={workspace.omniboxSelect} />
      </div>

      <AtlasFilterBar
        viewState={viewState}
        lists={listFacets}
        categoryStats={categoryStats}
        totalCount={totalCount}
        isSavingPreferences={mutations.isManagingLists}
        onChange={setViewState}
        onUpdatePreference={mutations.updatePreference}
        onMergeList={(request) =>
          mutations.mergeList(request, () =>
            setViewState((previous) =>
              replaceListFilter(previous, request.sourceListName, request.targetListName),
            ),
          )
        }
        onDeleteList={(request) =>
          mutations.deleteList(request, () => {
            if (request.mode === "DELETE_PLACES") {
              workspace.clearFocus();
            }
            setViewState((previous) => removeListFilter(previous, request.listName));
          })
        }
        onClear={workspace.clearFilters}
        onFitFiltered={workspace.fitFilteredPlaces}
        onBulkEditFiltered={workspace.bulkEditFiltered}
      />
    </header>
  );
}

interface AtlasSidePanelsProps {
  workspace: AtlasWorkspace;
  statsQuery: ReturnType<typeof useAtlasStats>;
  importStatus: ReturnType<typeof useImportStatus>["data"];
  dossierQuery: ReturnType<typeof useRegionDossier>;
  mutations: ReturnType<typeof useAtlasMutations>;
  filteredPlaceCount: number;
}

function AtlasSidePanels({
  workspace,
  statsQuery,
  importStatus,
  dossierQuery,
  mutations,
  filteredPlaceCount,
}: AtlasSidePanelsProps) {
  const { viewState, setViewState } = workspace;
  const dossierOpen = viewState.regionLevel !== "" && viewState.regionCode.length > 0;
  return (
    <>
      {viewState.statsOpen && (
        <TravelStatsPanel
          stats={statsQuery.data}
          isLoading={statsQuery.isLoading}
          isError={statsQuery.isError}
          onClose={() => setViewState((previous) => ({ ...previous, statsOpen: false }))}
          onFilterCategory={(categories) =>
            setViewState((previous) => ({ ...previous, categories }))
          }
          onSelectCountry={(countryCode) => workspace.selectRegion("COUNTRY", countryCode)}
          importSlot={
            import.meta.env.VITE_DEMO_MODE === "true" ? undefined : (
              <ImportStatusBadge
                mappedCount={statsQuery.data?.totalMappedPlaces ?? 0}
                status={importStatus}
              />
            )
          }
        />
      )}

      {dossierOpen && (
        <RegionDossierDrawer
          dossier={dossierQuery.data}
          isLoading={dossierQuery.isLoading}
          isError={dossierQuery.isError}
          isMutating={mutations.isMutating}
          activeFilterCount={hasActiveFilters(viewState) ? filteredPlaceCount : undefined}
          onClearFilters={workspace.clearFilters}
          onResetView={workspace.resetView}
          onClose={workspace.closeRegion}
          onSelectRegion={workspace.selectRegion}
          onSelectPlace={workspace.focusPlace}
          onToggleVisitStatus={mutations.updatePlace}
          onOpenBulkVisit={(targetPlaces, title) =>
            workspace.openBulkDialog({ title, places: targetPlaces })
          }
        />
      )}
    </>
  );
}

interface AtlasFocusLayerProps {
  workspace: AtlasWorkspace;
  listFacets: readonly ListFacetView[];
  visiblePinCount: number;
  mutations: ReturnType<typeof useAtlasMutations>;
}

function AtlasFocusLayer({
  workspace,
  listFacets,
  visiblePinCount,
  mutations,
}: AtlasFocusLayerProps) {
  const { selectedPlace, focusedCity, viewState } = workspace;
  if (selectedPlace) {
    return (
      <PlaceDetailCard
        key={selectedPlace.id}
        place={selectedPlace}
        lists={listFacets}
        isMutating={mutations.isMutating}
        offsetForStats={viewState.statsOpen}
        onClose={workspace.clearFocus}
        onUpdateVisitStatus={(place, status) =>
          mutations.updatePlace(place, status, workspace.applyFocusPatch(withVisitState))
        }
        onUpdateCategory={(place, nextCategory) =>
          mutations.updateCategory(
            place,
            nextCategory,
            workspace.applyFocusPatch(withCategoryState),
          )
        }
        onUpdateNote={(place, personalNote) =>
          mutations.updateNote(place, personalNote, workspace.applyFocusPatch(withNoteState))
        }
        onUpdateLists={(place, nextLists) =>
          mutations.updatePlaceLists(place, nextLists, workspace.applyFocusPatch(withListsState))
        }
        onDeletePlace={(place) => mutations.deletePlace(place, workspace.clearFocus)}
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
      offsetForStats={viewState.statsOpen}
      onOpenCountry={(countryCode) => workspace.selectRegion("COUNTRY", countryCode)}
      onClose={workspace.clearCity}
    />
  );
}

interface AtlasBulkLayerProps {
  workspace: AtlasWorkspace;
  unvisitedPlaces: AtlasPlaceView[];
  listFacets: readonly ListFacetView[];
  mutations: ReturnType<typeof useAtlasMutations>;
}

function AtlasBulkLayer({
  workspace,
  unvisitedPlaces,
  listFacets,
  mutations,
}: AtlasBulkLayerProps) {
  const { toast, bulkDialog, viewState } = workspace;
  const viewportBulkCount =
    unvisitedPlaces.length > 0 && unvisitedPlaces.length <= VIEWPORT_BULK_MAX_PLACES
      ? unvisitedPlaces.length
      : 0;
  return (
    <>
      <ViewportBulkPill
        count={viewportBulkCount}
        disabled={mutations.isMutating}
        onMarkVisible={() =>
          workspace.openBulkDialog({
            title: "Mark visible places as visited",
            places: unvisitedPlaces,
          })
        }
      />

      {bulkDialog && (
        <PlaceSelectionDialog
          key={bulkDialog.id}
          title={bulkDialog.title}
          subtitle={bulkDialog.subtitle}
          places={bulkDialog.places}
          isSubmitting={mutations.isBulkUpdating}
          onClose={workspace.closeBulkDialog}
          onMarkVisited={(ids) => mutations.updatePlaces(ids, "VISITED", workspace.closeBulkDialog)}
          onMarkUnvisited={(ids) =>
            mutations.updatePlaces(ids, "UNVISITED", workspace.closeBulkDialog)
          }
          secondaryActions={(selectedPlaceIds) => (
            <ListAssignActionBar
              selectedPlaceIds={selectedPlaceIds}
              lists={listFacets}
              defaultSourceList={viewState.lists[0] ?? ""}
              isSubmitting={mutations.isBulkUpdating}
              onAssign={(request) => mutations.bulkAssign(request, workspace.closeBulkDialog)}
            />
          )}
        />
      )}

      {toast && (
        <UndoToast
          message={toast.message}
          canUndo={toast.snapshots.length > 0}
          isRestoring={mutations.isRestoring}
          onUndo={() => mutations.undo(toast.snapshots, workspace.dismissToast)}
          onDismiss={workspace.dismissToast}
        />
      )}
    </>
  );
}

function AtlasShell() {
  const mapRef = useRef<AtlasMapHandle>(null);
  const headerRef = useRef<HTMLElement | null>(null);
  const [viewState, setViewState, offlineBasemap] = useAtlasViewState();
  const [viewport, setViewport] = useState<MapViewport | null>(null);
  const headerOffset = useMeasuredHeaderOffset(headerRef);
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
  const places = placesQuery.data?.places ?? NO_PLACES;
  const dossierPlaces = dossierQuery.data?.places ?? NO_PLACES;
  const workspace = useAtlasWorkspace({
    mapRef,
    viewState,
    setViewState,
    places,
    dossierPlaces,
    headerOffset,
  });
  const imports = useImportActions(workspace.notify);
  const mutations = useAtlasMutations(workspace.notify);
  const listFacets = useListFacetsForFiltering(statsQuery, setViewState);
  const visiblePinCount = visiblePlacesInViewport(places, viewport).length;
  const unvisitedPlaces = visibleUnvisitedPlaces(places, viewport);
  const highlightedPlaceIds = useMemo(
    () => workspace.bulkDialog?.places.map((place) => place.id) ?? NO_IDS,
    [workspace.bulkDialog],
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

  return (
    <main className="relative h-full w-full" style={overlayStyle}>
      <AtlasMapView
        ref={mapRef}
        projection={viewState.projection}
        basemap={offlineBasemap ? "offline" : viewState.basemap}
        places={workspace.mapPlaces}
        focusedCity={workspace.focusedCity}
        countrySummaries={countrySummariesQuery.data ?? NO_REGIONS}
        admin1Summaries={admin1SummariesQuery.data ?? NO_REGIONS}
        selectedCountryCode={selectedCountryCode}
        selectedRegionLevel={viewState.regionLevel}
        selectedRegionCode={viewState.regionCode}
        selectedPlaceId={workspace.selectedPlace?.id ?? null}
        highlightedPlaceIds={highlightedPlaceIds}
        areaSelectMode={workspace.areaSelectMode}
        colorBy={viewState.colorBy}
        lists={listFacets}
        onSelectPlace={workspace.selectPlaceById}
        onSelectRegion={workspace.selectRegion}
        onViewportChange={setViewport}
        onSelectAreaPlaces={workspace.selectAreaPlaces}
      />

      <BrandMarkButton onResetView={workspace.resetView} />

      <AtlasTopBar
        headerRef={headerRef}
        workspace={workspace}
        health={healthQuery}
        statsQuery={statsQuery}
        totalCount={placesQuery.data?.totalCount}
        listFacets={listFacets}
        categoryStats={statsQuery.data?.categories ?? NO_CATEGORY_STATS}
        imports={imports}
        mutations={mutations}
      />

      <AtlasSidePanels
        workspace={workspace}
        statsQuery={statsQuery}
        importStatus={importStatusQuery.data}
        dossierQuery={dossierQuery}
        mutations={mutations}
        filteredPlaceCount={places.length}
      />

      <AtlasFocusLayer
        workspace={workspace}
        listFacets={listFacets}
        visiblePinCount={visiblePinCount}
        mutations={mutations}
      />

      <MapLegend dossierOpen={dossierOpen} colorBy={viewState.colorBy} lists={listFacets} />

      <AtlasBulkLayer
        workspace={workspace}
        unvisitedPlaces={unvisitedPlaces}
        listFacets={listFacets}
        mutations={mutations}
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
