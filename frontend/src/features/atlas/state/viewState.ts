import { useEffect, useState } from "react";
import type { PlaceCategory } from "../../../api/client";
import { CATEGORY_OPTIONS, DERIVED_ROLE_OPTIONS, VISIT_STATUS_OPTIONS } from "./atlasLabels";

export type AtlasProjection = "globe" | "mercator";
export type AtlasBasemap = "atlas" | "street";
export type MapBasemap = AtlasBasemap | "offline";
export type RegionScope = "COUNTRY" | "ADMIN1";
export type VisitStatusFilter = "UNVISITED" | "VISITED" | "NEEDS_TRIAGE" | "";
export type DerivedRoleFilter = "PREFERRED_HOTEL" | "MUST_SEE" | "FAVORITE" | "BACKLOG" | "";
export type AtlasColorBy = "status" | "list" | "category";

export interface AtlasViewState {
  projection: AtlasProjection;
  basemap: AtlasBasemap;
  q: string;
  visitStatus: VisitStatusFilter;
  derivedRole: DerivedRoleFilter;
  categories: readonly PlaceCategory[];
  lists: readonly string[];
  regionLevel: RegionScope | "";
  regionCode: string;
  colorBy: AtlasColorBy;
  statsOpen: boolean;
}

const VALID_VISIT_STATUSES = new Set<string>(VISIT_STATUS_OPTIONS.map((o) => o.value));
const VALID_DERIVED_ROLES = new Set<string>(DERIVED_ROLE_OPTIONS.map((o) => o.value));
const VALID_CATEGORIES = new Set<string>(CATEGORY_OPTIONS.map((o) => o.value));
const VALID_REGION_LEVELS = new Set<string>(["COUNTRY", "ADMIN1"]);
const VALID_COLOR_BY = new Set<string>(["status", "list", "category"]);

export function defaultAtlasViewState(): AtlasViewState {
  return {
    projection: "globe",
    basemap: "atlas",
    q: "",
    visitStatus: "",
    derivedRole: "",
    categories: [],
    lists: [],
    regionLevel: "",
    regionCode: "",
    colorBy: "status",
    statsOpen: false,
  };
}

export function readAtlasViewState(search: string): AtlasViewState {
  const params = new URLSearchParams(search);
  const projectionParam = params.get("view");
  const basemapParam = params.get("basemap");
  const statusParam = params.get("status") ?? "";
  const roleParam = params.get("role") ?? "";
  const categoryParams = params
    .getAll("category")
    .filter((value) => VALID_CATEGORIES.has(value)) as PlaceCategory[];
  const listParams = params
    .getAll("list")
    .map((value) => value.trim())
    .filter((value) => value.length > 0);
  const regionLevelParam = params.get("regionLevel") ?? "";
  const colorByParam = params.get("colorBy") ?? "";
  const regionCodeParam = params.get("region")?.trim() ?? "";

  const regionLevel = parseEnum<RegionScope | "">(
    regionLevelParam,
    VALID_REGION_LEVELS,
    regionCodeParam.length > 0 ? "COUNTRY" : "",
  );

  return {
    projection: projectionParam === "map" ? "mercator" : "globe",
    basemap: basemapParam === "street" ? "street" : "atlas",
    q: params.get("q") ?? "",
    visitStatus: parseEnum<VisitStatusFilter>(statusParam, VALID_VISIT_STATUSES, ""),
    derivedRole: parseEnum<DerivedRoleFilter>(roleParam, VALID_DERIVED_ROLES, ""),
    categories: unique(categoryParams),
    lists: unique(listParams),
    regionLevel: regionCodeParam.length > 0 ? regionLevel : "",
    regionCode: regionLevel !== "" ? regionCodeParam : "",
    colorBy: parseEnum<AtlasColorBy>(colorByParam, VALID_COLOR_BY, "status"),
    statsOpen: params.get("stats") === "1",
  };
}

export function writeAtlasViewState(state: AtlasViewState, currentSearch: string): string {
  const params = new URLSearchParams(currentSearch);

  setOrDelete(params, "view", state.projection === "mercator" ? "map" : "");
  if (!isOfflineBasemap(currentSearch)) {
    setOrDelete(params, "basemap", state.basemap === "street" ? "street" : "");
  }
  setOrDelete(params, "q", state.q.trim());
  setOrDelete(params, "status", state.visitStatus);
  setOrDelete(params, "role", state.derivedRole);
  setAll(params, "category", state.categories);
  params.delete("account");
  setAll(params, "list", state.lists);

  if (state.regionLevel !== "" && state.regionCode.trim().length > 0) {
    params.set("regionLevel", state.regionLevel);
    params.set("region", state.regionCode.trim());
  } else {
    params.delete("regionLevel");
    params.delete("region");
  }

  setOrDelete(params, "colorBy", state.colorBy === "status" ? "" : state.colorBy);
  setOrDelete(params, "stats", state.statsOpen ? "1" : "");

  const serialized = params.toString();
  return serialized.length > 0 ? `?${serialized}` : "";
}

function isOfflineBasemap(search: string): boolean {
  return new URLSearchParams(search).get("basemap") === "offline";
}

export function useAtlasViewState() {
  const [viewState, setViewState] = useState(() => readAtlasViewState(window.location.search));
  const [offlineBasemap] = useState(() => isOfflineBasemap(window.location.search));
  useEffect(() => {
    const { pathname, search, hash } = window.location;
    const nextSearch = writeAtlasViewState(viewState, search);
    if (search !== nextSearch) {
      window.history.replaceState(null, "", `${pathname}${nextSearch}${hash}`);
    }
  }, [viewState]);
  return [viewState, setViewState, offlineBasemap] as const;
}

export function hasActiveFilters(state: AtlasViewState): boolean {
  return (
    state.q.trim().length > 0 ||
    state.visitStatus !== "" ||
    state.derivedRole !== "" ||
    state.categories.length > 0 ||
    state.lists.length > 0
  );
}

export function clearAtlasFilters(state: AtlasViewState): AtlasViewState {
  return {
    ...state,
    q: "",
    visitStatus: "",
    derivedRole: "",
    categories: [],
    lists: [],
  };
}

export function replaceListFilter(
  state: AtlasViewState,
  source: string,
  target: string,
): AtlasViewState {
  if (!state.lists.includes(source)) {
    return state;
  }
  return {
    ...state,
    lists: [...new Set(state.lists.map((name) => (name === source ? target : name)))],
  };
}

export function removeListFilter(state: AtlasViewState, listName: string): AtlasViewState {
  if (!state.lists.includes(listName)) {
    return state;
  }
  return { ...state, lists: state.lists.filter((name) => name !== listName) };
}

function parseEnum<T extends string>(value: string, valid: ReadonlySet<string>, fallback: T): T {
  return valid.has(value) ? (value as T) : fallback;
}

function unique<T>(values: readonly T[]): readonly T[] {
  return [...new Set(values)];
}

function setAll(params: URLSearchParams, key: string, values: readonly string[]): void {
  params.delete(key);
  for (const value of values) {
    params.append(key, value);
  }
}

function setOrDelete(params: URLSearchParams, key: string, value: string): void {
  if (value.length > 0) {
    params.set(key, value);
  } else {
    params.delete(key);
  }
}
