import {
  queryOptions,
  type UseMutationResult,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import {
  type AtlasFilterParams,
  type AtlasPlaceView,
  type BulkAssignListRequest,
  type DeleteListRequest,
  deletePlace,
  fetchAtlasHealth,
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
  type VisitStateSnapshotView,
  type VisitStatus,
} from "../../../api/client";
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

export function useAtlasHealth() {
  return useQuery({
    queryKey: ["atlas", "health"],
    queryFn: fetchAtlasHealth,
    retry: 1,
    staleTime: 30_000,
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

type NotifyVisitChange = (message: string, snapshots?: readonly VisitStateSnapshotView[]) => void;

type AtlasInvalidation = "success" | "settled";

function useAtlasMutation<TData, TVars>(
  mutationFn: (variables: TVars) => Promise<TData>,
  invalidateOn: AtlasInvalidation = "success",
) {
  const queryClient = useQueryClient();
  const invalidateAtlas = async () => {
    await queryClient.invalidateQueries({ queryKey: ["atlas"] });
  };
  return useMutation({
    mutationFn,
    ...(invalidateOn === "settled"
      ? { onSettled: invalidateAtlas }
      : { onSuccess: invalidateAtlas }),
  });
}

function useUpdatePlaceVisitStatus() {
  return useAtlasMutation(({ placeId, status }: { placeId: string; status: VisitStatus }) =>
    patchPlaceVisitStatus(placeId, status),
  );
}

function useUpdatePlaceCategory() {
  return useAtlasMutation(({ placeId, category }: { placeId: string; category: PlaceCategory }) =>
    patchPlaceCategory(placeId, category),
  );
}

export function useUpdatePlaceNote() {
  return useAtlasMutation(({ placeId, personalNote }: { placeId: string; personalNote: string }) =>
    patchPlaceNote(placeId, personalNote),
  );
}

export function useBulkUpdateVisitStatus() {
  return useAtlasMutation(
    ({ placeIds, targetStatus }: { placeIds: string[]; targetStatus: VisitStatus }) =>
      patchBulkVisitStatus(placeIds, targetStatus),
    "settled",
  );
}

export function useRestoreVisitStates() {
  return useAtlasMutation(
    (snapshots: readonly VisitStateSnapshotView[]) => postRestoreVisitStates(snapshots),
    "settled",
  );
}

function visitLabel(status: VisitStatus): string {
  return status === "VISITED" ? "visited" : "unvisited";
}

function plural(count: number | undefined): string {
  return count === 1 ? "" : "s";
}

function patchPlace(
  place: AtlasPlaceView,
  placeId: string,
  patch: Partial<AtlasPlaceView>,
): AtlasPlaceView {
  return place.id === placeId ? { ...place, ...patch } : place;
}

export function withVisitState(place: AtlasPlaceView, state: PlaceVisitStateView): AtlasPlaceView {
  return patchPlace(place, state.placeId, {
    visitStatus: state.status,
    visitSource: state.source,
    visitCount: state.visitCount,
    firstVisitedAt: state.firstVisitedAt,
    lastVisitedAt: state.lastVisitedAt,
  });
}

export function withCategoryState(
  place: AtlasPlaceView,
  state: PlaceCategoryStateView,
): AtlasPlaceView {
  return patchPlace(place, state.placeId, {
    category: state.category,
    subcategory: state.subcategory,
    categorySource: state.categorySource,
  });
}

export function withNoteState(place: AtlasPlaceView, state: PlaceNoteStateView): AtlasPlaceView {
  return patchPlace(place, state.placeId, { personalNote: state.personalNote });
}

export function withListsState(place: AtlasPlaceView, state: PlaceListsStateView): AtlasPlaceView {
  return patchPlace(place, state.placeId, {
    derivedRole: state.derivedRole,
    memberships: state.memberships,
  });
}

interface AtlasActionPlan<TData> {
  onDone?: (result: TData) => void;
  message?: (result: TData) => string;
  undoSnapshots?: (result: TData) => readonly VisitStateSnapshotView[];
  failure: string;
  after?: () => void;
}

function runAtlasAction<TData, TVars>(
  mutation: UseMutationResult<TData, Error, TVars>,
  notify: NotifyVisitChange,
  variables: TVars,
  plan: AtlasActionPlan<TData>,
): void {
  mutation.mutate(variables, {
    onSuccess: (result) => {
      plan.onDone?.(result);
      if (plan.message) {
        notify(plan.message(result), plan.undoSnapshots?.(result));
      }
    },
    onError: () => notify(plan.failure),
    onSettled: plan.after,
  });
}

function usePlaceMutationActions(notify: NotifyVisitChange) {
  const visitStatus = useUpdatePlaceVisitStatus();
  const category = useUpdatePlaceCategory();
  const note = useUpdatePlaceNote();
  const bulkVisit = useBulkUpdateVisitStatus();
  const restore = useRestoreVisitStates();
  const removePlace = useAtlasMutation((placeId: string) => deletePlace(placeId));
  return {
    isMutating:
      visitStatus.isPending ||
      category.isPending ||
      note.isPending ||
      bulkVisit.isPending ||
      restore.isPending ||
      removePlace.isPending,
    isBulkUpdating: bulkVisit.isPending,
    isRestoring: restore.isPending,
    deletePlace: (place: AtlasPlaceView, onDeleted: () => void) =>
      runAtlasAction(removePlace, notify, place.id, {
        onDone: onDeleted,
        message: () => `Deleted ${place.canonicalName}`,
        failure: `Could not delete ${place.canonicalName}`,
      }),
    updateCategory: (
      place: AtlasPlaceView,
      nextCategory: PlaceCategory,
      onUpdated: (result: PlaceCategoryStateView) => void = () => undefined,
    ) =>
      runAtlasAction(
        category,
        notify,
        { placeId: place.id, category: nextCategory },
        {
          onDone: onUpdated,
          message: () =>
            `Updated ${place.canonicalName} category to ${categoryLabel(nextCategory)}`,
          failure: `Could not update category for ${place.canonicalName}`,
        },
      ),
    updateNote: (
      place: AtlasPlaceView,
      personalNote: string,
      onUpdated: (result: PlaceNoteStateView) => void = () => undefined,
    ) =>
      runAtlasAction(
        note,
        notify,
        { placeId: place.id, personalNote },
        {
          onDone: onUpdated,
          message: () => `Saved note for ${place.canonicalName}`,
          failure: `Could not save note for ${place.canonicalName}`,
        },
      ),
    updatePlace: (
      place: AtlasPlaceView,
      status: VisitStatus,
      onUpdated: (result: PlaceVisitStateView) => void = () => undefined,
    ) =>
      runAtlasAction(
        visitStatus,
        notify,
        { placeId: place.id, status },
        {
          onDone: onUpdated,
          message: () => `Marked ${place.canonicalName} as ${visitLabel(status)}`,
          undoSnapshots: (result) => [result.previousState],
          failure: `Could not update ${place.canonicalName}`,
        },
      ),
    updatePlaces: (placeIds: string[], targetStatus: VisitStatus, onSettled: () => void) =>
      runAtlasAction(
        bulkVisit,
        notify,
        { placeIds, targetStatus },
        {
          message: (result) =>
            `Marked ${result.updatedCount} place${plural(result.updatedCount)} as ${visitLabel(
              targetStatus,
            )}`,
          undoSnapshots: (result) => result.previousStates,
          failure: "Could not update selected places",
          after: onSettled,
        },
      ),
    undo: (snapshots: readonly VisitStateSnapshotView[], onRestored: () => void) =>
      runAtlasAction(restore, notify, snapshots, {
        onDone: onRestored,
        failure: "Could not undo visit changes",
      }),
  };
}

function useListMutationActions(notify: NotifyVisitChange) {
  const bulkAssignList = useAtlasMutation(postBulkAssignList, "settled");
  const placeLists = useAtlasMutation(
    ({ placeId, lists }: { placeId: string; lists: readonly PlaceListEntryRequest[] }) =>
      putPlaceLists(placeId, lists),
  );
  const mergeList = useAtlasMutation(postMergeList);
  const removeList = useAtlasMutation(postDeleteList);
  const savePreference = useAtlasMutation(putListPreference);
  return {
    isMutating:
      bulkAssignList.isPending ||
      placeLists.isPending ||
      mergeList.isPending ||
      removeList.isPending,
    isBulkAssigning: bulkAssignList.isPending,
    isManagingLists: mergeList.isPending || removeList.isPending || savePreference.isPending,
    bulkAssign: (request: BulkAssignListRequest, onSettled: () => void) =>
      runAtlasAction(bulkAssignList, notify, request, {
        message: (result) =>
          `${request.mode === "MOVE" ? "Moved" : "Added"} ${result.assignedCount} place${plural(
            result.assignedCount,
          )} to ${result.targetListName}`,
        failure: "Could not update list memberships",
        after: onSettled,
      }),
    updatePlaceLists: (
      place: AtlasPlaceView,
      lists: readonly PlaceListEntryRequest[],
      onUpdated: (result: PlaceListsStateView) => void = () => undefined,
    ) =>
      runAtlasAction(
        placeLists,
        notify,
        { placeId: place.id, lists },
        {
          onDone: onUpdated,
          message: () => `Updated lists for ${place.canonicalName}`,
          failure: `Could not update lists for ${place.canonicalName}`,
        },
      ),
    mergeList: (request: MergeListRequest, onMerged: () => void = () => undefined) =>
      runAtlasAction(mergeList, notify, request, {
        onDone: onMerged,
        message: (result) =>
          `Moved ${result.movedPlaceCount} place${plural(result.movedPlaceCount)} from ${
            result.sourceListName
          } to ${result.targetListName}`,
        failure: `Could not merge ${request.sourceListName}`,
      }),
    deleteList: (request: DeleteListRequest, onDeleted: () => void = () => undefined) =>
      runAtlasAction(removeList, notify, request, {
        onDone: onDeleted,
        message: (result) =>
          result.mode === "DELETE_PLACES"
            ? `Deleted ${result.listName} and ${result.deletedPlaceCount} place${plural(
                result.deletedPlaceCount,
              )}`
            : `Removed list ${result.listName}`,
        failure: `Could not delete ${request.listName}`,
      }),
    updatePreference: (request: ListPreferenceRequest) =>
      runAtlasAction(savePreference, notify, request, {
        failure: `Could not update ${request.listName}`,
      }),
  };
}

export function useAtlasMutations(notify: NotifyVisitChange) {
  const placeActions = usePlaceMutationActions(notify);
  const listActions = useListMutationActions(notify);
  return {
    ...placeActions,
    ...listActions,
    isMutating: placeActions.isMutating || listActions.isMutating,
    isBulkUpdating: placeActions.isBulkUpdating || listActions.isBulkAssigning,
  };
}
