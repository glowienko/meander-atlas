import { queryOptions, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  type AtlasFilterParams,
  type AtlasPlaceView,
  type BulkAssignListRequest,
  type DeleteListRequest,
  deletePlace,
  fetchAtlasPlaces,
  fetchAtlasStats,
  fetchRegionDossier,
  fetchRegionSummaries,
  fetchUnifiedSearch,
  type ListPreferenceRequest,
  type MergeListRequest,
  type PlaceCategory,
  type PlaceCategoryStateView,
  type PlaceListEntryRequest,
  type PlaceListsStateView,
  type PlaceNoteStateView,
  type PlaceVisitStateView,
  patchBulkVisitStatus,
  patchPlaceCategory,
  patchPlaceNote,
  patchPlaceVisitStatus,
  postBulkAssignList,
  postDeleteList,
  postMergeList,
  postRestoreVisitStates,
  putListPreference,
  putPlaceLists,
  type RegionLevel,
  type SearchResultView,
  type VisitStateSnapshotView,
  type VisitStatus,
} from "../../api/client";
import { categoryLabel } from "./atlasLabels";
import type { AtlasViewState } from "./viewState";

export function toFilterParams(state: AtlasViewState): AtlasFilterParams {
  return {
    q: state.q,
    visitStatus: state.visitStatus,
    derivedRole: state.derivedRole,
    categories: [...state.categories],
    lists: [...state.lists],
  };
}

export function useAtlasPlaces(filters: AtlasFilterParams) {
  return useQuery({
    queryKey: ["atlas", "places", filters],
    queryFn: () => fetchAtlasPlaces(filters),
    staleTime: 15_000,
  });
}

export function useRegionSummaries(
  level: RegionLevel,
  countryCode: string | undefined,
  filters: AtlasFilterParams,
  enabled = true,
) {
  return useQuery({
    queryKey: ["atlas", "regions", level, countryCode ?? "", filters],
    queryFn: () => fetchRegionSummaries(level, countryCode, filters),
    enabled,
    staleTime: 15_000,
  });
}

export function regionDossierQuery(level: RegionLevel, code: string) {
  return queryOptions({
    queryKey: ["atlas", "dossier", level, code.trim()],
    queryFn: () => fetchRegionDossier(level, code.trim()),
    staleTime: 15_000,
  });
}

export function useRegionDossier(level: RegionLevel | "", code: string) {
  return useQuery({
    ...regionDossierQuery(level === "" ? "COUNTRY" : level, code),
    enabled: level !== "" && code.trim().length > 0,
  });
}

export function useUpdateListPreference() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (request: ListPreferenceRequest) => putListPreference(request),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ["atlas"] });
    },
  });
}

export function useAtlasStats() {
  return useQuery({
    queryKey: ["atlas", "stats"],
    queryFn: fetchAtlasStats,
    staleTime: 15_000,
  });
}

export const MIN_OMNIBOX_QUERY_LENGTH = 2;

export function useUnifiedSearch(query: string) {
  return useQuery({
    queryKey: ["atlas", "search", query.trim()],
    queryFn: () => fetchUnifiedSearch(query),
    enabled: query.trim().length >= MIN_OMNIBOX_QUERY_LENGTH,
    staleTime: 30_000,
  });
}

export function omniboxResultGroups(results: readonly SearchResultView[]) {
  const kinds = [...new Set(results.map((result) => result.kind))];
  return kinds.map((kind) => ({
    kind,
    entries: results.filter((result) => result.kind === kind),
  }));
}

function useUpdatePlaceVisitStatus() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ placeId, status }: { placeId: string; status: VisitStatus }) =>
      patchPlaceVisitStatus(placeId, status),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ["atlas"] });
    },
  });
}

function useUpdatePlaceCategory() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ placeId, category }: { placeId: string; category: PlaceCategory }) =>
      patchPlaceCategory(placeId, category),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ["atlas"] });
    },
  });
}

export function useUpdatePlaceNote() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ placeId, personalNote }: { placeId: string; personalNote: string }) =>
      patchPlaceNote(placeId, personalNote),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ["atlas"] });
    },
  });
}

export function useBulkUpdateVisitStatus() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ placeIds, targetStatus }: { placeIds: string[]; targetStatus: VisitStatus }) =>
      patchBulkVisitStatus(placeIds, targetStatus),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ["atlas"] });
    },
  });
}

export function useRestoreVisitStates() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (snapshots: readonly VisitStateSnapshotView[]) => postRestoreVisitStates(snapshots),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ["atlas"] });
    },
  });
}

type NotifyVisitChange = (message: string, snapshots?: readonly VisitStateSnapshotView[]) => void;

function visitLabel(status: VisitStatus): string {
  return status === "VISITED" ? "visited" : "unvisited";
}

export function withVisitState(place: AtlasPlaceView, state: PlaceVisitStateView): AtlasPlaceView {
  return place.id === state.placeId
    ? {
        ...place,
        visitStatus: state.status,
        visitSource: state.source,
        visitCount: state.visitCount,
        firstVisitedAt: state.firstVisitedAt,
        lastVisitedAt: state.lastVisitedAt,
      }
    : place;
}

export function withCategoryState(
  place: AtlasPlaceView,
  state: PlaceCategoryStateView,
): AtlasPlaceView {
  return place.id === state.placeId
    ? {
        ...place,
        category: state.category,
        subcategory: state.subcategory,
        categorySource: state.categorySource,
      }
    : place;
}

export function withNoteState(place: AtlasPlaceView, state: PlaceNoteStateView): AtlasPlaceView {
  return place.id === state.placeId ? { ...place, personalNote: state.personalNote } : place;
}

export function withListsState(place: AtlasPlaceView, state: PlaceListsStateView): AtlasPlaceView {
  return place.id === state.placeId
    ? {
        ...place,
        derivedRole: state.derivedRole,
        memberships: state.memberships,
      }
    : place;
}

export function useListActions(notify: NotifyVisitChange) {
  const queryClient = useQueryClient();
  const invalidateAtlas = async () => {
    await queryClient.invalidateQueries({ queryKey: ["atlas"] });
  };
  const bulkAssignMutation = useMutation({
    mutationFn: (request: BulkAssignListRequest) => postBulkAssignList(request),
    onSettled: invalidateAtlas,
  });
  const updateSingleMutation = useMutation({
    mutationFn: ({
      placeId,
      lists,
    }: {
      placeId: string;
      lists: readonly PlaceListEntryRequest[];
    }) => putPlaceLists(placeId, lists),
    onSuccess: invalidateAtlas,
  });
  const mergeMutation = useMutation({
    mutationFn: (request: MergeListRequest) => postMergeList(request),
    onSuccess: invalidateAtlas,
  });
  const deleteListMutation = useMutation({
    mutationFn: (request: DeleteListRequest) => postDeleteList(request),
    onSuccess: invalidateAtlas,
  });
  return {
    isMutating:
      bulkAssignMutation.isPending ||
      updateSingleMutation.isPending ||
      mergeMutation.isPending ||
      deleteListMutation.isPending,
    isBulkAssigning: bulkAssignMutation.isPending,
    isManagingLists: mergeMutation.isPending || deleteListMutation.isPending,
    bulkAssign: (request: BulkAssignListRequest, onSettled: () => void) =>
      bulkAssignMutation.mutate(request, {
        onSuccess: (result) => {
          const verb = request.mode === "MOVE" ? "Moved" : "Added";
          notify(
            `${verb} ${result.assignedCount} place${result.assignedCount === 1 ? "" : "s"} to ${result.targetListName}`,
          );
        },
        onError: () => notify("Could not update list memberships"),
        onSettled,
      }),
    updatePlaceLists: (
      place: AtlasPlaceView,
      lists: readonly PlaceListEntryRequest[],
      onUpdated: (result: PlaceListsStateView) => void = () => undefined,
    ) =>
      updateSingleMutation.mutate(
        { placeId: place.id, lists },
        {
          onSuccess: (result) => {
            onUpdated(result);
            notify(`Updated lists for ${place.canonicalName}`);
          },
          onError: () => notify(`Could not update lists for ${place.canonicalName}`),
        },
      ),
    mergeList: (request: MergeListRequest, onMerged: () => void = () => undefined) =>
      mergeMutation.mutate(request, {
        onSuccess: (result) => {
          onMerged();
          notify(
            `Moved ${result.movedPlaceCount} place${result.movedPlaceCount === 1 ? "" : "s"} from ${result.sourceListName} to ${result.targetListName}`,
          );
        },
        onError: () => notify(`Could not merge ${request.sourceListName}`),
      }),
    deleteList: (request: DeleteListRequest, onDeleted: () => void = () => undefined) =>
      deleteListMutation.mutate(request, {
        onSuccess: (result) => {
          onDeleted();
          notify(
            result.mode === "DELETE_PLACES"
              ? `Deleted ${result.listName} and ${result.deletedPlaceCount} place${result.deletedPlaceCount === 1 ? "" : "s"}`
              : `Removed list ${result.listName}`,
          );
        },
        onError: () => notify(`Could not delete ${request.listName}`),
      }),
  };
}

export function useVisitActions(notify: NotifyVisitChange) {
  const queryClient = useQueryClient();
  const single = useUpdatePlaceVisitStatus();
  const category = useUpdatePlaceCategory();
  const note = useUpdatePlaceNote();
  const bulk = useBulkUpdateVisitStatus();
  const restore = useRestoreVisitStates();
  const removePlace = useMutation({
    mutationFn: (placeId: string) => deletePlace(placeId),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ["atlas"] });
    },
  });
  return {
    isMutating:
      single.isPending ||
      category.isPending ||
      note.isPending ||
      bulk.isPending ||
      restore.isPending ||
      removePlace.isPending,
    isBulkUpdating: bulk.isPending,
    isRestoring: restore.isPending,
    deletePlace: (place: AtlasPlaceView, onDeleted: () => void) =>
      removePlace.mutate(place.id, {
        onSuccess: () => {
          onDeleted();
          notify(`Deleted ${place.canonicalName}`);
        },
        onError: () => notify(`Could not delete ${place.canonicalName}`),
      }),
    updateCategory: (
      place: AtlasPlaceView,
      nextCategory: PlaceCategory,
      onUpdated: (result: PlaceCategoryStateView) => void = () => undefined,
    ) =>
      category.mutate(
        { placeId: place.id, category: nextCategory },
        {
          onSuccess: (result) => {
            onUpdated(result);
            notify(`Updated ${place.canonicalName} category to ${categoryLabel(nextCategory)}`);
          },
          onError: () => notify(`Could not update category for ${place.canonicalName}`),
        },
      ),
    updateNote: (
      place: AtlasPlaceView,
      personalNote: string,
      onUpdated: (result: PlaceNoteStateView) => void = () => undefined,
    ) =>
      note.mutate(
        { placeId: place.id, personalNote },
        {
          onSuccess: (result) => {
            onUpdated(result);
            notify(`Saved note for ${place.canonicalName}`);
          },
          onError: () => notify(`Could not save note for ${place.canonicalName}`),
        },
      ),
    updatePlace: (
      place: AtlasPlaceView,
      status: VisitStatus,
      onUpdated: (result: PlaceVisitStateView) => void = () => undefined,
    ) =>
      single.mutate(
        { placeId: place.id, status },
        {
          onSuccess: (result) => {
            onUpdated(result);
            notify(`Marked ${place.canonicalName} as ${visitLabel(status)}`, [
              result.previousState,
            ]);
          },
          onError: () => notify(`Could not update ${place.canonicalName}`),
        },
      ),
    updatePlaces: (placeIds: string[], targetStatus: VisitStatus, onSettled: () => void) =>
      bulk.mutate(
        { placeIds, targetStatus },
        {
          onSuccess: ({ updatedCount, previousStates }) =>
            notify(
              `Marked ${updatedCount} place${updatedCount === 1 ? "" : "s"} as ${visitLabel(targetStatus)}`,
              previousStates,
            ),
          onError: () => notify("Could not update selected places"),
          onSettled,
        },
      ),
    undo: (snapshots: readonly VisitStateSnapshotView[], onRestored: () => void) =>
      restore.mutate(snapshots, {
        onSuccess: onRestored,
        onError: () => notify("Could not undo visit changes"),
      }),
  };
}
