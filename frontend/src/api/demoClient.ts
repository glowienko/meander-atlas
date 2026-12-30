import { createInitialDemoPlaces, DEMO_LIST_PREFERENCES } from "../demo/demoDataset";
import {
  DEMO_CITIES,
  DEMO_REGIONS,
  type DemoRegionMeta,
  EARTH_LAND_AREA_KM2,
} from "../demo/demoRegions";
import type { AtlasFilterParams } from "./client";
import type { components } from "./schema";

type AtlasHealthView = components["schemas"]["AtlasHealthView"];
type AtlasPlaceView = components["schemas"]["AtlasPlaceView"];
type AtlasPlacesResponse = components["schemas"]["AtlasPlacesResponse"];
type AtlasStatsView = components["schemas"]["AtlasStatsView"];
type BulkAssignListRequest = components["schemas"]["BulkAssignListRequest"];
type BulkAssignListResultView = components["schemas"]["BulkAssignListResultView"];
type BulkVisitStatusResultView = components["schemas"]["BulkVisitStatusResultView"];
type CategoryStatView = components["schemas"]["CategoryStatView"];
type CountryStatView = components["schemas"]["CountryStatView"];
type DeleteListRequest = components["schemas"]["DeleteListRequest"];
type DeleteListResultView = components["schemas"]["DeleteListResultView"];
type DerivedRole = AtlasPlaceView["derivedRole"];
type ImportStatusView = components["schemas"]["ImportStatusView"];
type ListFacetView = components["schemas"]["ListFacetView"];
type ListKind = ListFacetView["listKind"];
type ListPreferenceRequest = components["schemas"]["ListPreferenceRequest"];
type ListPreferenceView = components["schemas"]["ListPreferenceView"];
type LocalImportSummaryView = components["schemas"]["LocalImportSummaryView"];
type MergeListRequest = components["schemas"]["MergeListRequest"];
type MergeListResultView = components["schemas"]["MergeListResultView"];
type PlaceCategory = AtlasPlaceView["category"];
type PlaceCategoryStateView = components["schemas"]["PlaceCategoryStateView"];
type PlaceListEntryRequest = components["schemas"]["PlaceListEntryRequest"];
type PlaceListsStateView = components["schemas"]["PlaceListsStateView"];
type PlaceMembershipView = components["schemas"]["PlaceMembershipView"];
type PlaceNoteStateView = components["schemas"]["PlaceNoteStateView"];
type PlaceVisitStateView = components["schemas"]["PlaceVisitStateView"];
type RegionDossierView = components["schemas"]["RegionDossierView"];
type RegionLevel = RegionSummaryView["level"];
type RegionSummaryView = components["schemas"]["RegionSummaryView"];
type RestoreVisitStatesResultView = components["schemas"]["RestoreVisitStatesResultView"];
type SearchResultView = components["schemas"]["SearchResultView"];
type SubcategoryStatView = components["schemas"]["SubcategoryStatView"];
type UnifiedSearchResponse = components["schemas"]["UnifiedSearchResponse"];
type VisitStateSnapshotView = components["schemas"]["VisitStateSnapshotView"];
type VisitStatus = AtlasPlaceView["visitStatus"];

interface DemoStore {
  placesById: Map<string, AtlasPlaceView>;
  preferencesByName: Map<string, ListPreferenceView>;
}

interface Counter {
  total: number;
  visited: number;
}

interface SubcategoryCounter extends Counter {
  category: PlaceCategory;
  subcategory: string;
}

interface ListCounter {
  kind: ListKind;
  count: number;
}

const ANTARCTICA_CODES = new Set(["AQ", "ATA"]);
const MAX_SEARCH_RESULTS = 20;
const MAX_TOP_SUBCATEGORIES = 15;
const MAX_PERSONAL_NOTE_LENGTH = 2000;
const LIST_NAME_MAX_LENGTH = 160;
const DEFAULT_LIST_KIND: ListKind = "CUSTOM";
const COLOR_HEX_PATTERN = /^#[0-9A-Fa-f]{6}$/;

const LIST_KIND_RANK: Readonly<Record<ListKind, number>> = {
  STARRED: 5,
  FAVORITE: 4,
  WANT_TO_GO: 3,
  CUSTOM: 2,
  REVIEW: 1,
};

const COUNTRY_META_BY_CODE = new Map<string, DemoRegionMeta>(
  DEMO_REGIONS.filter((region) => region.level === "COUNTRY").map((region) => [
    region.code,
    region,
  ]),
);

const ADMIN1_META_BY_CODE = new Map<string, DemoRegionMeta>(
  DEMO_REGIONS.filter((region) => region.level === "ADMIN1").map((region) => [region.code, region]),
);

const ADMIN1_BY_COUNTRY = new Map<string, DemoRegionMeta[]>();
for (const region of DEMO_REGIONS) {
  if (region.level === "ADMIN1") {
    const existing = ADMIN1_BY_COUNTRY.get(region.countryCode) ?? [];
    existing.push(region);
    ADMIN1_BY_COUNTRY.set(region.countryCode, existing);
  }
}

function normalizeText(value: string): string {
  return value
    .normalize("NFD")
    .replace(/\p{Diacritic}/gu, "")
    .toLowerCase()
    .replace(/ł/g, "l")
    .replace(/ı/g, "i")
    .replace(/ø/g, "o")
    .replace(/đ/g, "d")
    .replace(/ß/g, "ss")
    .trim();
}

function strongestListKind(current: ListKind, candidate: ListKind): ListKind {
  return LIST_KIND_RANK[candidate] > LIST_KIND_RANK[current] ? candidate : current;
}

function resolveEditableListKind(rawKind: ListKind | undefined): ListKind {
  return rawKind === undefined || rawKind === "REVIEW" ? DEFAULT_LIST_KIND : rawKind;
}

function requireListName(rawName: string): string {
  const trimmed = rawName.trim();
  if (trimmed.length === 0) {
    throw new Error("listName must not be blank");
  }
  return trimmed;
}

function resolveDerivedRole(
  category: PlaceCategory,
  memberships: readonly PlaceMembershipView[],
): DerivedRole {
  if (memberships.some((item) => item.listKind === "STARRED")) {
    return category === "HOTEL" ? "PREFERRED_HOTEL" : "MUST_SEE";
  }
  if (memberships.some((item) => item.listKind === "FAVORITE")) {
    return "FAVORITE";
  }
  return "BACKLOG";
}

function clonePlace(place: AtlasPlaceView): AtlasPlaceView {
  return {
    ...place,
    memberships: place.memberships.map((item) => ({ ...item })),
  };
}

function copyOptionalField<T extends object, K extends keyof T>(
  target: T,
  key: K,
  value: T[K] | undefined,
): void {
  if (value !== undefined) {
    target[key] = value;
  }
}

function snapshotVisitState(place: AtlasPlaceView): VisitStateSnapshotView {
  const snapshot: VisitStateSnapshotView = {
    placeId: place.id,
    status: place.visitStatus,
    visitCount: place.visitCount,
  };
  copyOptionalField(snapshot, "source", place.visitSource);
  copyOptionalField(snapshot, "firstVisitedAt", place.firstVisitedAt);
  copyOptionalField(snapshot, "lastVisitedAt", place.lastVisitedAt);
  return snapshot;
}

function matchesQuery(place: AtlasPlaceView, normalizedQuery: string): boolean {
  if (normalizedQuery.length === 0) {
    return true;
  }
  const fields: Array<string | undefined> = [
    place.canonicalName,
    place.cityName,
    ...place.memberships.map((membership) => membership.note),
  ];
  return fields.some((field) => field && normalizeText(field).includes(normalizedQuery));
}

function matchesSelections(place: AtlasPlaceView, filters: AtlasFilterParams): boolean {
  const categories = filters.categories ?? [];
  if (categories.length > 0 && !categories.includes(place.category)) {
    return false;
  }
  const lists = filters.lists ?? [];
  if (lists.length > 0 && !place.memberships.some((item) => lists.includes(item.listName))) {
    return false;
  }
  const country = filters.countryCode?.trim() ?? "";
  return country.length === 0 || place.countryCode === country;
}

function matchesFilters(
  place: AtlasPlaceView,
  filters: AtlasFilterParams,
  includeVisitStatus: boolean,
): boolean {
  const query = filters.q ? normalizeText(filters.q) : "";
  const statusOk =
    !includeVisitStatus || !filters.visitStatus || place.visitStatus === filters.visitStatus;
  const roleOk = !filters.derivedRole || place.derivedRole === filters.derivedRole;
  return statusOk && roleOk && matchesQuery(place, query) && matchesSelections(place, filters);
}

function sortPlacesByName(places: AtlasPlaceView[]): AtlasPlaceView[] {
  return places.sort((a, b) => a.canonicalName.localeCompare(b.canonicalName));
}

function summarizeRegion(
  region: DemoRegionMeta,
  places: readonly AtlasPlaceView[],
): RegionSummaryView {
  let visitedPlaces = 0;
  let unvisitedPlaces = 0;
  let needsTriagePlaces = 0;
  for (const place of places) {
    if (place.visitStatus === "VISITED") {
      visitedPlaces += 1;
    } else if (place.visitStatus === "NEEDS_TRIAGE") {
      needsTriagePlaces += 1;
    } else {
      unvisitedPlaces += 1;
    }
  }
  const totalPlaces = places.length;
  return {
    id: region.id,
    level: region.level,
    code: region.code,
    countryCode: region.countryCode,
    name: region.name,
    minLng: region.minLng,
    minLat: region.minLat,
    maxLng: region.maxLng,
    maxLat: region.maxLat,
    totalPlaces,
    visitedPlaces,
    unvisitedPlaces,
    needsTriagePlaces,
    completionRatio: totalPlaces === 0 ? 0 : visitedPlaces / totalPlaces,
  };
}

function scoreMatch(candidate: string, normalizedQuery: string): number {
  const normalizedCandidate = normalizeText(candidate);
  if (normalizedCandidate === normalizedQuery) {
    return 100;
  }
  if (normalizedCandidate.startsWith(normalizedQuery)) {
    return 80;
  }
  if (normalizedCandidate.includes(` ${normalizedQuery}`)) {
    return 65;
  }
  return normalizedCandidate.includes(normalizedQuery) ? 45 : 0;
}

function bumpCounter<K>(map: Map<K, Counter>, key: K, visited: boolean): void {
  const entry = map.get(key) ?? { total: 0, visited: 0 };
  entry.total += 1;
  if (visited) {
    entry.visited += 1;
  }
  map.set(key, entry);
}

function computeCountryStats(countryCounts: Map<string, Counter>) {
  let visitedCountries = 0;
  let countryVisitedAreaKm2 = 0;
  const countries: CountryStatView[] = Array.from(countryCounts.entries())
    .map(([countryCode, counts]) => {
      const meta = COUNTRY_META_BY_CODE.get(countryCode);
      if (counts.visited > 0) {
        visitedCountries += 1;
        if (meta && !ANTARCTICA_CODES.has(meta.code)) {
          countryVisitedAreaKm2 += meta.areaKm2;
        }
      }
      return {
        countryCode,
        countryName: meta?.name ?? countryCode,
        totalPlaces: counts.total,
        visitedPlaces: counts.visited,
      };
    })
    .sort(
      (a, b) =>
        b.visitedPlaces - a.visitedPlaces ||
        b.totalPlaces - a.totalPlaces ||
        a.countryCode.localeCompare(b.countryCode),
    );
  return { countries, visitedCountries, countryVisitedAreaKm2 };
}

function computeAdmin1Coverage(admin1Counts: Map<string, Counter>) {
  let visitedAdmin1Regions = 0;
  let admin1VisitedAreaKm2 = 0;
  for (const [admin1Code, counts] of admin1Counts.entries()) {
    if (counts.visited > 0) {
      visitedAdmin1Regions += 1;
      const meta = ADMIN1_META_BY_CODE.get(admin1Code);
      if (meta && !ANTARCTICA_CODES.has(meta.countryCode)) {
        admin1VisitedAreaKm2 += meta.areaKm2;
      }
    }
  }
  return { visitedAdmin1Regions, admin1VisitedAreaKm2 };
}

function buildListFacets(
  listCounts: Map<string, ListCounter>,
  preferencesByName: Map<string, ListPreferenceView>,
): ListFacetView[] {
  const names = new Set<string>([...listCounts.keys(), ...preferencesByName.keys()]);
  return Array.from(names)
    .map((listName) => {
      const countEntry = listCounts.get(listName);
      const pref = preferencesByName.get(listName);
      const facet: ListFacetView = {
        listName,
        listKind: countEntry?.kind ?? DEFAULT_LIST_KIND,
        placeCount: countEntry?.count ?? 0,
        hidden: pref?.hidden ?? false,
      };
      copyOptionalField(facet, "colorHex", pref?.colorHex);
      return facet;
    })
    .sort((a, b) => b.placeCount - a.placeCount || a.listName.localeCompare(b.listName));
}

function recordPlaceMemberships(
  memberships: readonly PlaceMembershipView[],
  listCounts: Map<string, ListCounter>,
): void {
  for (const membership of memberships) {
    const entry = listCounts.get(membership.listName);
    if (entry) {
      entry.count += 1;
      entry.kind = strongestListKind(entry.kind, membership.listKind);
    } else {
      listCounts.set(membership.listName, { kind: membership.listKind, count: 1 });
    }
  }
}

function recordSubcategory(
  place: AtlasPlaceView,
  visited: boolean,
  subcategoryCounts: Map<string, SubcategoryCounter>,
): void {
  if (!place.subcategory) {
    return;
  }
  const key = `${place.category}::${place.subcategory}`;
  const entry = subcategoryCounts.get(key) ?? {
    category: place.category,
    subcategory: place.subcategory,
    total: 0,
    visited: 0,
  };
  entry.total += 1;
  if (visited) {
    entry.visited += 1;
  }
  subcategoryCounts.set(key, entry);
}

function buildAtlasStats(store: DemoStore): AtlasStatsView {
  const places = Array.from(store.placesById.values());
  let visitedPlaces = 0;
  let unvisitedPlaces = 0;
  let needsTriagePlaces = 0;
  const countryCounts = new Map<string, Counter>();
  const admin1Counts = new Map<string, Counter>();
  const categoryCounts = new Map<PlaceCategory, Counter>();
  const subcategoryCounts = new Map<string, SubcategoryCounter>();
  const listCounts = new Map<string, ListCounter>();

  for (const place of places) {
    const visited = place.visitStatus === "VISITED";
    if (visited) {
      visitedPlaces += 1;
    } else if (place.visitStatus === "NEEDS_TRIAGE") {
      needsTriagePlaces += 1;
    } else {
      unvisitedPlaces += 1;
    }
    if (place.countryCode) {
      bumpCounter(countryCounts, place.countryCode, visited);
    }
    if (place.admin1Code) {
      bumpCounter(admin1Counts, place.admin1Code, visited);
    }
    bumpCounter(categoryCounts, place.category, visited);
    recordSubcategory(place, visited, subcategoryCounts);
    recordPlaceMemberships(place.memberships, listCounts);
  }

  const { countries, visitedCountries, countryVisitedAreaKm2 } = computeCountryStats(countryCounts);
  const { visitedAdmin1Regions, admin1VisitedAreaKm2 } = computeAdmin1Coverage(admin1Counts);
  const categories: CategoryStatView[] = Array.from(categoryCounts.entries())
    .filter(([, counts]) => counts.total > 0)
    .map(([category, counts]) => ({
      category,
      totalCount: counts.total,
      visitedCount: counts.visited,
    }))
    .sort((a, b) => b.totalCount - a.totalCount || a.category.localeCompare(b.category));
  const topSubcategories: SubcategoryStatView[] = Array.from(subcategoryCounts.values())
    .sort((a, b) => b.total - a.total || a.subcategory.localeCompare(b.subcategory))
    .slice(0, MAX_TOP_SUBCATEGORIES)
    .map((entry) => ({
      category: entry.category,
      subcategory: entry.subcategory,
      totalCount: entry.total,
      visitedCount: entry.visited,
    }));

  return {
    totalMappedPlaces: places.length,
    visitedPlaces,
    unvisitedPlaces,
    needsTriagePlaces,
    totalSavedCountries: countryCounts.size,
    visitedCountries,
    totalSavedAdmin1Regions: admin1Counts.size,
    visitedAdmin1Regions,
    earthLandCoverage: {
      earthLandAreaKm2: EARTH_LAND_AREA_KM2,
      countryVisitedAreaKm2,
      countryVisitedRatio: countryVisitedAreaKm2 / EARTH_LAND_AREA_KM2,
      admin1VisitedAreaKm2,
      admin1VisitedRatio: admin1VisitedAreaKm2 / EARTH_LAND_AREA_KM2,
    },
    countries,
    categories,
    topSubcategories,
    lists: buildListFacets(listCounts, store.preferencesByName),
  };
}

const SEARCH_KIND_RANK: Readonly<Record<SearchResultView["kind"], number>> = {
  PLACE: 0,
  CITY: 1,
  ADMIN1: 2,
  COUNTRY: 3,
};

function sortSearchBucket(bucket: SearchResultView[]): SearchResultView[] {
  return bucket.sort((a, b) => b.score - a.score || a.label.localeCompare(b.label));
}

function searchPlaces(places: Iterable<AtlasPlaceView>, normalized: string): SearchResultView[] {
  const results: SearchResultView[] = [];
  for (const place of places) {
    const cityScore = place.cityName ? scoreMatch(place.cityName, normalized) - 10 : 0;
    const score = Math.max(scoreMatch(place.canonicalName, normalized), cityScore);
    if (score > 0) {
      const sublabel = [place.cityName, place.countryCode].filter(Boolean).join(", ");
      results.push({
        kind: "PLACE",
        id: place.id,
        label: place.canonicalName,
        sublabel: sublabel.length > 0 ? sublabel : undefined,
        lat: place.lat,
        lng: place.lng,
        zoom: 14,
        score: score + 2,
      });
    }
  }
  return results;
}

function isPrefixMatch(candidate: string, normalizedQuery: string): boolean {
  return normalizeText(candidate).startsWith(normalizedQuery);
}

interface ScoredCity {
  result: SearchResultView;
  prefixMatch: boolean;
  population: number;
}

function searchCities(normalized: string): SearchResultView[] {
  const matches: ScoredCity[] = [];
  for (const city of DEMO_CITIES) {
    const score = Math.max(
      scoreMatch(city.name, normalized),
      scoreMatch(city.asciiName, normalized),
    );
    if (score > 0) {
      matches.push({
        result: {
          kind: "CITY",
          id: city.id,
          label: city.name,
          sublabel: city.countryCode,
          lat: city.lat,
          lng: city.lng,
          zoom: 10,
          score: score + 1,
        },
        prefixMatch:
          isPrefixMatch(city.name, normalized) || isPrefixMatch(city.asciiName, normalized),
        population: city.population,
      });
    }
  }
  return matches
    .sort(
      (a, b) =>
        Number(b.prefixMatch) - Number(a.prefixMatch) ||
        b.population - a.population ||
        b.result.score - a.result.score ||
        a.result.label.localeCompare(b.result.label),
    )
    .map((entry) => entry.result);
}

function searchRegions(normalized: string): SearchResultView[] {
  const results: SearchResultView[] = [];
  for (const region of DEMO_REGIONS) {
    const codeScore = region.level === "COUNTRY" ? scoreMatch(region.code, normalized) - 5 : 0;
    const score = Math.max(scoreMatch(region.name, normalized), codeScore);
    if (score > 0) {
      const countryName = COUNTRY_META_BY_CODE.get(region.countryCode)?.name;
      const sublabel =
        region.level === "COUNTRY"
          ? region.code
          : countryName
            ? `${countryName} (${region.code})`
            : region.code;
      results.push({
        kind: region.level,
        id: region.code,
        label: region.name,
        sublabel,
        lat: (region.minLat + region.maxLat) / 2,
        lng: (region.minLng + region.maxLng) / 2,
        bbox: {
          minLng: region.minLng,
          minLat: region.minLat,
          maxLng: region.maxLng,
          maxLat: region.maxLat,
        },
        score: region.level === "COUNTRY" ? score + 1 : score,
      });
    }
  }
  return results;
}

function searchDemoAtlas(store: DemoStore, query: string): UnifiedSearchResponse {
  const normalized = normalizeText(query);
  if (normalized.length === 0) {
    return { results: [] };
  }
  const regions = searchRegions(normalized);
  const cityResults = searchCities(normalized);
  const cityRank = new Map(cityResults.map((item, index) => [item.id, index]));
  const buckets = [
    sortSearchBucket(searchPlaces(store.placesById.values(), normalized)),
    cityResults,
    sortSearchBucket(regions.filter((item) => item.kind === "ADMIN1")),
    sortSearchBucket(regions.filter((item) => item.kind === "COUNTRY")),
  ];
  const maxLen = Math.max(...buckets.map((bucket) => bucket.length));
  const interleaved: SearchResultView[] = [];
  for (let round = 0; round < maxLen && interleaved.length < MAX_SEARCH_RESULTS; round += 1) {
    for (const bucket of buckets) {
      const item = bucket[round];
      if (item && interleaved.length < MAX_SEARCH_RESULTS) {
        interleaved.push(item);
      }
    }
  }
  interleaved.sort((a, b) => {
    const kindDiff = SEARCH_KIND_RANK[a.kind] - SEARCH_KIND_RANK[b.kind];
    if (kindDiff !== 0) {
      return kindDiff;
    }
    if (a.kind === "CITY" && b.kind === "CITY") {
      return (cityRank.get(a.id) ?? 0) - (cityRank.get(b.id) ?? 0);
    }
    return b.score - a.score || a.label.localeCompare(b.label);
  });
  return { results: interleaved };
}

function preserveEmptiedLists(store: DemoStore, candidateNames: Iterable<string>): void {
  const candidates = new Set<string>();
  for (const name of candidateNames) {
    if (name.length > 0 && !store.preferencesByName.has(name)) {
      candidates.add(name);
    }
  }
  if (candidates.size === 0) {
    return;
  }
  for (const place of store.placesById.values()) {
    for (const membership of place.memberships) {
      candidates.delete(membership.listName);
    }
    if (candidates.size === 0) {
      return;
    }
  }
  for (const listName of candidates) {
    store.preferencesByName.set(listName, { listName, hidden: false });
  }
}

function updateExistingMembership(
  item: PlaceMembershipView,
  targetKind: ListKind,
  noteToUse: string | undefined,
  keepStrongest: boolean,
): PlaceMembershipView {
  const next: PlaceMembershipView = {
    ...item,
    listKind: keepStrongest ? strongestListKind(item.listKind, targetKind) : targetKind,
  };
  const existingNote = item.note && item.note.trim().length > 0 ? item.note : undefined;
  const resolvedNote = existingNote ?? noteToUse;
  if (resolvedNote) {
    next.note = resolvedNote;
  }
  return next;
}

function mergeMemberships(
  existing: readonly PlaceMembershipView[],
  targetListName: string,
  targetKind: ListKind,
  fallbackNote?: string,
  keepStrongest = true,
): PlaceMembershipView[] {
  const noteToUse = fallbackNote && fallbackNote.trim().length > 0 ? fallbackNote : undefined;
  if (existing.some((item) => item.listName === targetListName)) {
    return existing.map((item) =>
      item.listName === targetListName
        ? updateExistingMembership(item, targetKind, noteToUse, keepStrongest)
        : item,
    );
  }
  const added: PlaceMembershipView = { listName: targetListName, listKind: targetKind };
  if (noteToUse) {
    added.note = noteToUse;
  }
  return [...existing, added];
}

function deduplicateListEntries(entries: readonly PlaceListEntryRequest[]): PlaceMembershipView[] {
  const byName = new Map<string, ListKind>();
  for (const entry of entries) {
    const trimmed = requireListName(entry.listName);
    if (byName.has(trimmed)) {
      continue;
    }
    byName.set(trimmed, resolveEditableListKind(entry.listKind));
  }
  return Array.from(byName.entries()).map(([listName, listKind]) => ({ listName, listKind }));
}

function applyVisitTransition(
  place: AtlasPlaceView,
  targetStatus: VisitStatus,
  source: "MANUAL_SINGLE" | "MANUAL_BULK",
): VisitStateSnapshotView {
  const previousState = snapshotVisitState(place);
  place.visitStatus = targetStatus;
  place.visitSource = source;
  if (targetStatus === "VISITED") {
    const now = new Date().toISOString();
    place.visitCount = Math.max(1, place.visitCount);
    place.firstVisitedAt = place.firstVisitedAt ?? now;
    place.lastVisitedAt = now;
  } else if (targetStatus === "UNVISITED") {
    place.visitCount = 0;
    delete place.firstVisitedAt;
    delete place.lastVisitedAt;
  }
  return previousState;
}

function restoreVisitSnapshot(place: AtlasPlaceView, snapshot: VisitStateSnapshotView): void {
  place.visitStatus = snapshot.status;
  place.visitCount = snapshot.visitCount;
  if (snapshot.source) {
    place.visitSource = snapshot.source;
  } else {
    delete place.visitSource;
  }
  if (snapshot.firstVisitedAt) {
    place.firstVisitedAt = snapshot.firstVisitedAt;
  } else {
    delete place.firstVisitedAt;
  }
  if (snapshot.lastVisitedAt) {
    place.lastVisitedAt = snapshot.lastVisitedAt;
  } else {
    delete place.lastVisitedAt;
  }
}

function requirePlace(store: DemoStore, placeId: string): AtlasPlaceView {
  const place = store.placesById.get(placeId);
  if (!place) {
    throw new Error(`Demo place not found: ${placeId}`);
  }
  return place;
}

function inferListKind(store: DemoStore, listName: string): ListKind {
  let best: ListKind | undefined;
  for (const place of store.placesById.values()) {
    for (const membership of place.memberships) {
      if (membership.listName === listName) {
        best = best ? strongestListKind(best, membership.listKind) : membership.listKind;
      }
    }
  }
  return best ?? DEFAULT_LIST_KIND;
}

function compareRegionSummaries(a: RegionSummaryView, b: RegionSummaryView): number {
  return (
    b.visitedPlaces - a.visitedPlaces ||
    b.totalPlaces - a.totalPlaces ||
    a.name.localeCompare(b.name)
  );
}

function queryRegionSummaries(
  store: DemoStore,
  level: RegionLevel,
  countryCode: string | undefined,
  filters: AtlasFilterParams,
): RegionSummaryView[] {
  const grouped = new Map<string, AtlasPlaceView[]>();
  for (const place of store.placesById.values()) {
    if (!matchesFilters(place, filters, false)) {
      continue;
    }
    const key = level === "COUNTRY" ? place.countryCode : place.admin1Code;
    if (key) {
      const bucket = grouped.get(key) ?? [];
      bucket.push(place);
      grouped.set(key, bucket);
    }
  }
  if (level === "COUNTRY") {
    return DEMO_REGIONS.filter((region) => region.level === "COUNTRY")
      .map((region) => summarizeRegion(region, grouped.get(region.code) ?? []))
      .filter((summary) => summary.totalPlaces > 0)
      .sort(compareRegionSummaries);
  }
  const trimmedCountry = countryCode?.trim() ?? "";
  return trimmedCountry.length === 0
    ? []
    : (ADMIN1_BY_COUNTRY.get(trimmedCountry) ?? [])
        .map((region) => summarizeRegion(region, grouped.get(region.code) ?? []))
        .filter((summary) => summary.totalPlaces > 0)
        .sort(compareRegionSummaries);
}

function queryRegionDossier(store: DemoStore, level: RegionLevel, code: string): RegionDossierView {
  const region =
    level === "COUNTRY" ? COUNTRY_META_BY_CODE.get(code) : ADMIN1_META_BY_CODE.get(code);
  if (!region) {
    throw new Error(`Demo region not found: ${level}/${code}`);
  }
  const placesInRegion = Array.from(store.placesById.values()).filter((place) =>
    level === "COUNTRY" ? place.countryCode === code : place.admin1Code === code,
  );
  const childRegions: RegionSummaryView[] =
    level === "COUNTRY"
      ? (ADMIN1_BY_COUNTRY.get(code) ?? [])
          .map((child) =>
            summarizeRegion(
              child,
              placesInRegion.filter((place) => place.admin1Code === child.code),
            ),
          )
          .filter((summary) => summary.totalPlaces > 0)
          .sort(compareRegionSummaries)
      : [];
  return {
    region: summarizeRegion(region, placesInRegion),
    childRegions,
    places: sortPlacesByName(placesInRegion.map(clonePlace)),
  };
}

function updatePreference(store: DemoStore, request: ListPreferenceRequest): ListPreferenceView {
  const listName = requireListName(request.listName);
  if (listName.length > LIST_NAME_MAX_LENGTH) {
    throw new Error(`listName must be at most ${LIST_NAME_MAX_LENGTH} characters`);
  }
  const nextColor = request.colorHex?.trim() ?? "";
  if (nextColor.length > 0 && !COLOR_HEX_PATTERN.test(nextColor)) {
    throw new Error(`colorHex must match #RRGGBB: ${nextColor}`);
  }
  const next: ListPreferenceView = {
    listName,
    hidden: request.hidden ?? false,
  };
  if (nextColor.length > 0) {
    next.colorHex = nextColor;
  }
  store.preferencesByName.set(listName, next);
  return { ...next };
}

function mergeList(store: DemoStore, request: MergeListRequest): MergeListResultView {
  const sourceName = requireListName(request.sourceListName);
  const targetName = requireListName(request.targetListName);
  if (sourceName === targetName) {
    throw new Error("sourceListName must differ from targetListName");
  }
  const targetKind = resolveEditableListKind(
    request.targetListKind ?? inferListKind(store, targetName),
  );
  let movedPlaceCount = 0;
  for (const place of store.placesById.values()) {
    const source = place.memberships.find((item) => item.listName === sourceName);
    if (!source) {
      continue;
    }
    const withoutSource = place.memberships.filter((item) => item.listName !== sourceName);
    place.memberships = mergeMemberships(withoutSource, targetName, targetKind, source.note);
    place.derivedRole = resolveDerivedRole(place.category, place.memberships);
    movedPlaceCount += 1;
  }
  store.preferencesByName.delete(sourceName);
  return {
    sourceListName: sourceName,
    targetListName: targetName,
    targetListKind: targetKind,
    movedPlaceCount,
    removedMembershipCount: movedPlaceCount,
  };
}

function removeList(store: DemoStore, request: DeleteListRequest): DeleteListResultView {
  const listName = requireListName(request.listName);
  let deletedPlaceCount = 0;
  let removedMembershipCount = 0;
  for (const [id, place] of Array.from(store.placesById.entries())) {
    if (!place.memberships.some((item) => item.listName === listName)) {
      continue;
    }
    if (request.mode === "DELETE_PLACES") {
      store.placesById.delete(id);
      deletedPlaceCount += 1;
      removedMembershipCount += 1;
    } else {
      place.memberships = place.memberships.filter((item) => item.listName !== listName);
      place.derivedRole = resolveDerivedRole(place.category, place.memberships);
      removedMembershipCount += 1;
    }
  }
  store.preferencesByName.delete(listName);
  return { listName, mode: request.mode, deletedPlaceCount, removedMembershipCount };
}

function assignPlaceToList(
  place: AtlasPlaceView,
  targetName: string,
  targetKind: ListKind,
  moveMode: boolean,
  sourceToRemove: string,
): { assigned: number; removed: number; removedListNames: string[] } {
  let next = place.memberships;
  const removedListNames: string[] = [];
  if (moveMode) {
    if (sourceToRemove.length > 0) {
      if (sourceToRemove !== targetName) {
        next = next.filter((item) => {
          if (item.listName === sourceToRemove && item.listKind !== "REVIEW") {
            removedListNames.push(item.listName);
            return false;
          }
          return true;
        });
      }
    } else {
      next = next.filter((item) => {
        if (item.listName !== targetName && item.listKind !== "REVIEW") {
          removedListNames.push(item.listName);
          return false;
        }
        return true;
      });
    }
  }
  place.memberships = mergeMemberships(next, targetName, targetKind, undefined, false);
  place.derivedRole = resolveDerivedRole(place.category, place.memberships);
  return { assigned: 1, removed: removedListNames.length, removedListNames };
}

function bulkAssignList(
  store: DemoStore,
  request: BulkAssignListRequest,
): BulkAssignListResultView {
  const targetName = requireListName(request.targetListName);
  const targetKind = resolveEditableListKind(request.listKind);
  const moveMode = request.mode === "MOVE";
  const sourceToRemove = moveMode ? (request.sourceListName?.trim() ?? "") : "";
  const removedListNames: string[] = [];
  let assignedCount = 0;
  let removedCount = 0;
  for (const placeId of new Set(request.placeIds)) {
    const place = store.placesById.get(placeId);
    if (!place) {
      continue;
    }
    const delta = assignPlaceToList(place, targetName, targetKind, moveMode, sourceToRemove);
    assignedCount += delta.assigned;
    removedCount += delta.removed;
    removedListNames.push(...delta.removedListNames);
  }
  if (moveMode) {
    preserveEmptiedLists(store, removedListNames);
  }
  return { assignedCount, removedCount, targetListName: targetName, listKind: targetKind };
}

export interface DemoAtlasClient {
  fetchAtlasHealth: () => Promise<AtlasHealthView>;
  fetchAtlasPlaces: (filters: AtlasFilterParams) => Promise<AtlasPlacesResponse>;
  fetchRegionSummaries: (
    level: RegionLevel,
    countryCode: string | undefined,
    filters: AtlasFilterParams,
  ) => Promise<RegionSummaryView[]>;
  fetchRegionDossier: (level: RegionLevel, code: string) => Promise<RegionDossierView>;
  fetchAtlasStats: () => Promise<AtlasStatsView>;
  fetchUnifiedSearch: (query: string) => Promise<UnifiedSearchResponse>;
  patchPlaceVisitStatus: (placeId: string, status: VisitStatus) => Promise<PlaceVisitStateView>;
  patchPlaceCategory: (
    placeId: string,
    category: PlaceCategory,
    subcategory?: string,
  ) => Promise<PlaceCategoryStateView>;
  patchPlaceNote: (placeId: string, personalNote: string) => Promise<PlaceNoteStateView>;
  putPlaceLists: (
    placeId: string,
    lists: readonly PlaceListEntryRequest[],
  ) => Promise<PlaceListsStateView>;
  deletePlace: (placeId: string) => Promise<void>;
  putListPreference: (request: ListPreferenceRequest) => Promise<ListPreferenceView>;
  postMergeList: (request: MergeListRequest) => Promise<MergeListResultView>;
  postDeleteList: (request: DeleteListRequest) => Promise<DeleteListResultView>;
  postBulkAssignList: (request: BulkAssignListRequest) => Promise<BulkAssignListResultView>;
  patchBulkVisitStatus: (
    placeIds: string[],
    targetStatus: VisitStatus,
  ) => Promise<BulkVisitStatusResultView>;
  postRestoreVisitStates: (
    snapshots: readonly VisitStateSnapshotView[],
  ) => Promise<RestoreVisitStatesResultView>;
  fetchImportStatus: () => Promise<ImportStatusView>;
  postLocalImport: () => Promise<LocalImportSummaryView>;
}

function updateSingleVisitStatus(
  store: DemoStore,
  placeId: string,
  status: VisitStatus,
): PlaceVisitStateView {
  const place = requirePlace(store, placeId);
  const previousState =
    place.visitStatus === "VISITED" && status === "NEEDS_TRIAGE"
      ? snapshotVisitState(place)
      : applyVisitTransition(place, status, "MANUAL_SINGLE");
  const response: PlaceVisitStateView = {
    placeId: place.id,
    status: place.visitStatus,
    source: place.visitSource,
    visitCount: place.visitCount,
    previousState,
  };
  copyOptionalField(response, "firstVisitedAt", place.firstVisitedAt);
  copyOptionalField(response, "lastVisitedAt", place.lastVisitedAt);
  return response;
}

function replacePlaceLists(
  store: DemoStore,
  placeId: string,
  lists: readonly PlaceListEntryRequest[],
): PlaceListsStateView {
  const place = requirePlace(store, placeId);
  const previousListNames = place.memberships
    .filter((item) => item.listKind !== "REVIEW")
    .map((item) => item.listName);
  const existingByName = new Map(place.memberships.map((item) => [item.listName, item]));
  const dedupedTargets = deduplicateListEntries(lists).map((entry) => {
    const existing = existingByName.get(entry.listName);
    return existing ? { ...existing, listKind: entry.listKind } : entry;
  });
  const targetNames = new Set(dedupedTargets.map((entry) => entry.listName));
  const preservedReviews = place.memberships.filter(
    (item) => item.listKind === "REVIEW" && !targetNames.has(item.listName),
  );
  const nextMemberships = [...dedupedTargets, ...preservedReviews];
  place.memberships = nextMemberships;
  place.derivedRole = resolveDerivedRole(place.category, nextMemberships);
  preserveEmptiedLists(store, previousListNames);
  return {
    placeId: place.id,
    derivedRole: place.derivedRole,
    memberships: nextMemberships.map((item) => ({ ...item })),
  };
}

function updateBulkVisitStatus(
  store: DemoStore,
  placeIds: readonly string[],
  targetStatus: VisitStatus,
): BulkVisitStatusResultView {
  const previousStates: VisitStateSnapshotView[] = [];
  for (const placeId of new Set(placeIds)) {
    const place = store.placesById.get(placeId);
    if (!place || (place.visitStatus === "VISITED" && targetStatus === "NEEDS_TRIAGE")) {
      continue;
    }
    previousStates.push(applyVisitTransition(place, targetStatus, "MANUAL_BULK"));
  }
  return { updatedCount: previousStates.length, previousStates };
}

export function createDemoAtlasClient(
  initialPlaces: readonly AtlasPlaceView[] = createInitialDemoPlaces(),
): DemoAtlasClient {
  const store: DemoStore = {
    placesById: new Map(initialPlaces.map((place) => [place.id, clonePlace(place)])),
    preferencesByName: new Map(DEMO_LIST_PREFERENCES.map((pref) => [pref.listName, { ...pref }])),
  };

  return {
    async fetchAtlasHealth() {
      return { status: "UP", database: "demo-memory", postgisVersion: "static" };
    },
    async fetchAtlasPlaces(filters) {
      const places = sortPlacesByName(
        Array.from(store.placesById.values())
          .filter((place) => matchesFilters(place, filters, true))
          .map(clonePlace),
      );
      return { places, totalCount: places.length };
    },
    async fetchRegionSummaries(level, countryCode, filters) {
      return queryRegionSummaries(store, level, countryCode, filters);
    },
    async fetchRegionDossier(level, code) {
      return queryRegionDossier(store, level, code);
    },
    async fetchAtlasStats() {
      return buildAtlasStats(store);
    },
    async fetchUnifiedSearch(query) {
      return searchDemoAtlas(store, query);
    },
    async patchPlaceVisitStatus(placeId, status) {
      return updateSingleVisitStatus(store, placeId, status);
    },
    async patchPlaceCategory(placeId, category, subcategory) {
      const place = requirePlace(store, placeId);
      place.category = category;
      place.categorySource = "MANUAL";
      const trimmedSub = subcategory?.trim() ?? "";
      if (trimmedSub.length > 0) {
        place.subcategory = trimmedSub;
      } else {
        delete place.subcategory;
      }
      place.derivedRole = resolveDerivedRole(place.category, place.memberships);
      const response: PlaceCategoryStateView = {
        placeId: place.id,
        category: place.category,
        categorySource: place.categorySource,
      };
      copyOptionalField(response, "subcategory", place.subcategory);
      return response;
    },
    async patchPlaceNote(placeId, personalNote) {
      const place = requirePlace(store, placeId);
      const trimmed = personalNote.trim();
      if (trimmed.length > MAX_PERSONAL_NOTE_LENGTH) {
        throw new Error(`personalNote must be at most ${MAX_PERSONAL_NOTE_LENGTH} characters`);
      }
      if (trimmed.length > 0) {
        place.personalNote = trimmed;
      } else {
        delete place.personalNote;
      }
      const response: PlaceNoteStateView = { placeId: place.id };
      copyOptionalField(response, "personalNote", place.personalNote);
      return response;
    },
    async putPlaceLists(placeId, lists) {
      return replacePlaceLists(store, placeId, lists);
    },
    async deletePlace(placeId) {
      requirePlace(store, placeId);
      store.placesById.delete(placeId);
    },
    async putListPreference(request) {
      return updatePreference(store, request);
    },
    async postMergeList(request) {
      return mergeList(store, request);
    },
    async postDeleteList(request) {
      return removeList(store, request);
    },
    async postBulkAssignList(request) {
      return bulkAssignList(store, request);
    },
    async patchBulkVisitStatus(placeIds, targetStatus) {
      return updateBulkVisitStatus(store, placeIds, targetStatus);
    },
    async postRestoreVisitStates(snapshots) {
      let restoredCount = 0;
      for (const snapshot of snapshots) {
        const place = store.placesById.get(snapshot.placeId);
        if (place) {
          restoreVisitSnapshot(place, snapshot);
          restoredCount += 1;
        }
      }
      return { restoredCount };
    },
    async fetchImportStatus() {
      return {
        accounts: [],
        approximatePlaceCount: 0,
        completedBatches: 0,
        enrichedPlaceCount: 0,
        enrichmentRunning: false,
        failedOrUnresolvableCount: 0,
        pendingCoordinateLookupCount: 0,
        pendingEnrichmentCount: 0,
        pendingResolutionCount: 0,
        retryableFailureCount: 0,
      };
    },
    async postLocalImport() {
      return {
        accounts: [],
        totalCsvCidMatched: 0,
        totalPlacesCreated: 0,
        totalPlacesMerged: 0,
        totalQueuedResolutionJobs: 0,
        totalTimelineMarkedTriage: 0,
        totalTimelineMatchedVisited: 0,
        totalTimelineSkippedVisits: 0,
        totalTimelineUnmatched: 0,
      };
    },
  };
}

const defaultDemoClient = createDemoAtlasClient();

export function getDemoAtlasClient(): DemoAtlasClient {
  return defaultDemoClient;
}
