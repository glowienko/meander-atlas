import createClient from "openapi-fetch";
import type { DemoAtlasClient } from "./demoClient";
import type { components, paths } from "./schema";

let demoClientPromise: Promise<DemoAtlasClient> | undefined;

function loadDemoClient(): Promise<DemoAtlasClient> {
  if (!demoClientPromise) {
    demoClientPromise = import("./demoClient")
      .then((module) => module.getDemoAtlasClient())
      .catch((error: unknown) => {
        demoClientPromise = undefined;
        throw error;
      });
  }
  return demoClientPromise;
}

export type AtlasHealthView = components["schemas"]["AtlasHealthView"];
export type AtlasPlaceView = components["schemas"]["AtlasPlaceView"];
export type AtlasPlacesResponse = components["schemas"]["AtlasPlacesResponse"];
export type RegionSummaryView = components["schemas"]["RegionSummaryView"];
export type RegionDossierView = components["schemas"]["RegionDossierView"];
export type AtlasStatsView = components["schemas"]["AtlasStatsView"];
export type ListFacetView = components["schemas"]["ListFacetView"];
export type CategoryStatView = components["schemas"]["CategoryStatView"];
export type ListPreferenceRequest = components["schemas"]["ListPreferenceRequest"];
export type ListPreferenceView = components["schemas"]["ListPreferenceView"];
export type PlaceVisitStateView = components["schemas"]["PlaceVisitStateView"];
export type PlaceCategoryStateView = components["schemas"]["PlaceCategoryStateView"];
export type PlaceNoteStateView = components["schemas"]["PlaceNoteStateView"];
export type PlaceListsStateView = components["schemas"]["PlaceListsStateView"];
export type PlaceListEntryRequest = components["schemas"]["PlaceListEntryRequest"];
export type BulkAssignListRequest = components["schemas"]["BulkAssignListRequest"];
export type BulkAssignListResultView = components["schemas"]["BulkAssignListResultView"];
export type MergeListRequest = components["schemas"]["MergeListRequest"];
export type MergeListResultView = components["schemas"]["MergeListResultView"];
export type DeleteListMode = components["schemas"]["DeleteListRequest"]["mode"];
export type DeleteListRequest = components["schemas"]["DeleteListRequest"];
export type DeleteListResultView = components["schemas"]["DeleteListResultView"];
export type ListAssignMode = BulkAssignListRequest["mode"];
export type ListKind = ListFacetView["listKind"];
export type BulkVisitStatusResultView = components["schemas"]["BulkVisitStatusResultView"];
export type RestoreVisitStatesResultView = components["schemas"]["RestoreVisitStatesResultView"];
export type VisitStateSnapshotView = components["schemas"]["VisitStateSnapshotView"];
export type AccountImportSummaryView = components["schemas"]["AccountImportSummaryView"];
export type LocalImportSummaryView = components["schemas"]["LocalImportSummaryView"];
export type ImportStatusView = components["schemas"]["ImportStatusView"];
export type UnifiedSearchResponse = components["schemas"]["UnifiedSearchResponse"];
export type SearchResultView = components["schemas"]["SearchResultView"];
export type SearchKind = SearchResultView["kind"];
export type CoordSource = AtlasPlaceView["coordSource"];
export type VisitSource = NonNullable<AtlasPlaceView["visitSource"]>;
export type VisitStatus = AtlasPlaceView["visitStatus"];
export type DerivedRole = AtlasPlaceView["derivedRole"];
export type PlaceCategory = AtlasPlaceView["category"];
export type RegionLevel = RegionSummaryView["level"];

export interface AtlasFilterParams {
  q?: string;
  visitStatus?: VisitStatus | "";
  derivedRole?: DerivedRole | "";
  categories?: PlaceCategory[];
  lists?: string[];
  countryCode?: string;
}

export const apiClient = createClient<paths>({
  baseUrl: "",
});

function unwrapResponse<T>(
  result: { data?: T; error?: unknown; response: Response },
  label: string,
): T {
  if (
    result.error ||
    !result.response.ok ||
    (result.data === undefined && result.response.status !== 204)
  ) {
    throw new Error(`${label} failed with status ${result.response.status}`);
  }
  return result.data as T;
}

export async function fetchAtlasHealth(): Promise<AtlasHealthView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).fetchAtlasHealth();
  }
  return unwrapResponse(await apiClient.GET("/api/v1/atlas/health"), "Atlas health request");
}

export async function fetchAtlasPlaces(filters: AtlasFilterParams): Promise<AtlasPlacesResponse> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).fetchAtlasPlaces(filters);
  }
  return unwrapResponse(
    await apiClient.GET("/api/v1/atlas/places", {
      params: {
        query: {
          q: nonEmpty(filters.q),
          visitStatus: nonEmptyEnum(filters.visitStatus),
          derivedRole: nonEmptyEnum(filters.derivedRole),
          category: filters.categories,
          list: filters.lists,
          countryCode: nonEmpty(filters.countryCode),
        },
      },
    }),
    "Atlas places request",
  );
}

export async function fetchRegionSummaries(
  level: RegionLevel,
  countryCode: string | undefined,
  filters: AtlasFilterParams,
): Promise<RegionSummaryView[]> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).fetchRegionSummaries(level, countryCode, filters);
  }
  return unwrapResponse(
    await apiClient.GET("/api/v1/atlas/regions", {
      params: {
        query: {
          level,
          countryCode: nonEmpty(countryCode),
          q: nonEmpty(filters.q),
          derivedRole: nonEmptyEnum(filters.derivedRole),
          category: filters.categories,
          list: filters.lists,
        },
      },
    }),
    "Atlas regions request",
  );
}

export async function fetchRegionDossier(
  level: RegionLevel,
  code: string,
): Promise<RegionDossierView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).fetchRegionDossier(level, code);
  }
  return unwrapResponse(
    await apiClient.GET("/api/v1/atlas/regions/{level}/{code}", {
      params: {
        path: { level, code },
      },
    }),
    "Region dossier request",
  );
}

export async function putListPreference(
  request: ListPreferenceRequest,
): Promise<ListPreferenceView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).putListPreference(request);
  }
  return unwrapResponse(
    await apiClient.PUT("/api/v1/atlas/lists/preferences", { body: request }),
    "Update list preference",
  );
}

export async function fetchAtlasStats(): Promise<AtlasStatsView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).fetchAtlasStats();
  }
  return unwrapResponse(await apiClient.GET("/api/v1/atlas/stats"), "Atlas stats request");
}

export async function fetchUnifiedSearch(query: string): Promise<UnifiedSearchResponse> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).fetchUnifiedSearch(query);
  }
  return unwrapResponse(
    await apiClient.GET("/api/v1/atlas/search", {
      params: { query: { q: query.trim() } },
    }),
    "Atlas search request",
  );
}

export async function patchPlaceVisitStatus(
  placeId: string,
  status: VisitStatus,
): Promise<PlaceVisitStateView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).patchPlaceVisitStatus(placeId, status);
  }
  return unwrapResponse(
    await apiClient.PATCH("/api/v1/atlas/places/{id}/visit-status", {
      params: { path: { id: placeId } },
      body: { status },
    }),
    "Update place status",
  );
}

export async function patchPlaceCategory(
  placeId: string,
  category: PlaceCategory,
  subcategory?: string,
): Promise<PlaceCategoryStateView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).patchPlaceCategory(placeId, category, subcategory);
  }
  return unwrapResponse(
    await apiClient.PATCH("/api/v1/atlas/places/{id}/category", {
      params: { path: { id: placeId } },
      body: { category, subcategory },
    }),
    "Update place category",
  );
}

export async function patchPlaceNote(
  placeId: string,
  personalNote: string,
): Promise<PlaceNoteStateView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).patchPlaceNote(placeId, personalNote);
  }
  return unwrapResponse(
    await apiClient.PATCH("/api/v1/atlas/places/{id}/note", {
      params: { path: { id: placeId } },
      body: { personalNote },
    }),
    "Update place note",
  );
}

export async function putPlaceLists(
  placeId: string,
  lists: readonly PlaceListEntryRequest[],
): Promise<PlaceListsStateView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).putPlaceLists(placeId, lists);
  }
  return unwrapResponse(
    await apiClient.PUT("/api/v1/atlas/places/{id}/lists", {
      params: { path: { id: placeId } },
      body: { lists: [...lists] },
    }),
    "Update place lists",
  );
}

export async function deletePlace(placeId: string): Promise<void> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).deletePlace(placeId);
  }
  unwrapResponse<void>(
    await apiClient.DELETE("/api/v1/atlas/places/{id}", {
      params: { path: { id: placeId } },
    }),
    "Delete place",
  );
}

export async function postMergeList(request: MergeListRequest): Promise<MergeListResultView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).postMergeList(request);
  }
  return unwrapResponse(
    await apiClient.POST("/api/v1/atlas/lists/merge", { body: request }),
    "Merge list",
  );
}

export async function postDeleteList(request: DeleteListRequest): Promise<DeleteListResultView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).postDeleteList(request);
  }
  return unwrapResponse(
    await apiClient.POST("/api/v1/atlas/lists/delete", { body: request }),
    "Delete list",
  );
}

export async function postBulkAssignList(
  request: BulkAssignListRequest,
): Promise<BulkAssignListResultView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).postBulkAssignList(request);
  }
  const results = await sendInChunks(request.placeIds, async (batch) =>
    unwrapResponse(
      await apiClient.POST("/api/v1/atlas/lists/bulk-assign", {
        body: { ...request, placeIds: batch },
      }),
      "Bulk assign places to list",
    ),
  );
  const first = results[0];
  return {
    assignedCount: sum(results.map((result) => result.assignedCount)),
    removedCount: sum(results.map((result) => result.removedCount)),
    targetListName: first?.targetListName ?? request.targetListName,
    listKind: first?.listKind ?? request.listKind ?? "CUSTOM",
  };
}

export const BULK_BATCH_SIZE = 500;

export function chunkItems<T>(items: readonly T[], size = BULK_BATCH_SIZE): T[][] {
  const safeSize = Math.max(1, Math.floor(size));
  return Array.from({ length: Math.ceil(items.length / safeSize) }, (_, index) =>
    items.slice(index * safeSize, (index + 1) * safeSize),
  );
}

async function sendInChunks<T, R>(
  items: readonly T[],
  send: (chunk: T[]) => Promise<R>,
  rollback: (applied: readonly R[]) => Promise<unknown> = async () => undefined,
): Promise<R[]> {
  const applied: R[] = [];
  for (const chunk of chunkItems(items)) {
    try {
      applied.push(await send(chunk));
    } catch (error) {
      await rollback(applied).catch(() => undefined);
      throw error;
    }
  }
  return applied;
}

function sum(values: readonly number[]): number {
  return values.reduce((total, value) => total + value, 0);
}

export async function patchBulkVisitStatus(
  placeIds: string[],
  targetStatus: VisitStatus,
): Promise<BulkVisitStatusResultView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).patchBulkVisitStatus(placeIds, targetStatus);
  }
  const results = await sendInChunks(
    placeIds,
    async (batch) =>
      unwrapResponse(
        await apiClient.PATCH("/api/v1/atlas/places/bulk-visit-status", {
          body: { placeIds: batch, targetStatus },
        }),
        "Bulk update visit status",
      ),
    (applied) => postRestoreVisitStates(applied.flatMap((result) => result.previousStates)),
  );
  return {
    updatedCount: sum(results.map((result) => result.updatedCount)),
    previousStates: results.flatMap((result) => result.previousStates),
  };
}

export async function postRestoreVisitStates(
  snapshots: readonly VisitStateSnapshotView[],
): Promise<RestoreVisitStatesResultView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).postRestoreVisitStates(snapshots);
  }
  const results = await sendInChunks(snapshots, async (batch) =>
    unwrapResponse(
      await apiClient.POST("/api/v1/atlas/places/bulk-visit-status/restore", {
        body: { snapshots: batch },
      }),
      "Restore visit states",
    ),
  );
  return { restoredCount: sum(results.map((result) => result.restoredCount)) };
}

export async function fetchImportStatus(): Promise<ImportStatusView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).fetchImportStatus();
  }
  return unwrapResponse(await apiClient.GET("/api/v1/imports/status"), "Import status request");
}

export async function postLocalImport(): Promise<LocalImportSummaryView> {
  if (import.meta.env.VITE_DEMO_MODE === "true") {
    return (await loadDemoClient()).postLocalImport();
  }
  return unwrapResponse(await apiClient.POST("/api/v1/imports/local"), "Local import request");
}

function nonEmpty(value: string | undefined): string | undefined {
  if (!value) {
    return undefined;
  }
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : undefined;
}

function nonEmptyEnum<T extends string>(value: T | "" | undefined): T | undefined {
  return value && value.length > 0 ? value : undefined;
}
