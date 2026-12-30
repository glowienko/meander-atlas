import { beforeEach, describe, expect, it } from "vitest";
import { DEMO_REGIONS, EARTH_LAND_AREA_KM2 } from "../demo/demoRegions";
import { createDemoAtlasClient, type DemoAtlasClient } from "./demoClient";

async function firstDemoPlace(target: DemoAtlasClient) {
  const place = (await target.fetchAtlasPlaces({})).places[0];
  if (!place) {
    throw new Error("Expected demo place");
  }
  return place;
}

describe("demoClient", () => {
  let client: DemoAtlasClient;

  beforeEach(() => {
    client = createDemoAtlasClient();
  });

  it("reports static demo health and idle import status", async () => {
    const health = await client.fetchAtlasHealth();
    expect(health).toEqual({
      status: "UP",
      database: "demo-memory",
      postgisVersion: "static",
    });

    const status = await client.fetchImportStatus();
    expect(status.enrichmentRunning).toBe(false);
    expect(status.accounts).toEqual([]);

    const importResult = await client.postLocalImport();
    expect(importResult.totalPlacesCreated).toBe(0);
    expect(importResult.accounts).toEqual([]);
  });

  it("filters places diacritic-insensitively and ignores presentation-only preferences", async () => {
    const krakowPlaces = await client.fetchAtlasPlaces({ q: "krakow" });
    expect(krakowPlaces.totalCount).toBeGreaterThan(0);
    expect(krakowPlaces.places.some((place) => place.canonicalName === "Wawel Royal Castle")).toBe(
      true,
    );

    const beforeHide = await client.fetchAtlasPlaces({ lists: ["Mediterranean Classics"] });
    expect(beforeHide.totalCount).toBeGreaterThan(0);

    await client.putListPreference({
      listName: "Mediterranean Classics",
      hidden: true,
      colorHex: "#123456",
    });
    const afterHide = await client.fetchAtlasPlaces({ lists: ["Mediterranean Classics"] });
    expect(afterHide.totalCount).toBe(beforeHide.totalCount);

    const clearedPref = await client.putListPreference({
      listName: "Mediterranean Classics",
      colorHex: "",
    });
    expect(clearedPref.colorHex).toBeUndefined();
    expect(clearedPref.hidden).toBe(false);

    const multiCategory = await client.fetchAtlasPlaces({
      categories: ["MUSEUM", "SACRAL"],
      visitStatus: "VISITED",
    });
    expect(multiCategory.totalCount).toBeGreaterThan(0);
    expect(
      multiCategory.places.every(
        (place) =>
          (place.category === "MUSEUM" || place.category === "SACRAL") &&
          place.visitStatus === "VISITED",
      ),
    ).toBe(true);
  });

  it("computes separate country and admin1 Earth land stats and keeps empty preference lists", async () => {
    const stats = await client.fetchAtlasStats();
    const { earthLandCoverage } = stats;

    expect(earthLandCoverage.earthLandAreaKm2).toBe(EARTH_LAND_AREA_KM2);
    expect(earthLandCoverage.countryVisitedAreaKm2).toBeGreaterThan(0);
    expect(earthLandCoverage.admin1VisitedAreaKm2).toBeGreaterThan(0);
    expect(earthLandCoverage.countryVisitedAreaKm2).not.toBe(
      earthLandCoverage.admin1VisitedAreaKm2,
    );
    expect(earthLandCoverage.countryVisitedRatio).toBeCloseTo(
      earthLandCoverage.countryVisitedAreaKm2 / EARTH_LAND_AREA_KM2,
      8,
    );
    expect(earthLandCoverage.admin1VisitedRatio).toBeCloseTo(
      earthLandCoverage.admin1VisitedAreaKm2 / EARTH_LAND_AREA_KM2,
      8,
    );

    expect(stats.countries.length).toBeGreaterThan(10);
    expect(stats.categories.every((category) => category.totalCount > 0)).toBe(true);
    expect(stats.topSubcategories.length).toBeLessThanOrEqual(15);

    const archived = stats.lists.find((list) => list.listName === "Archived Wish List");
    expect(archived).toBeDefined();
    expect(archived?.placeCount).toBe(0);
    expect(archived?.hidden).toBe(true);
  });

  it("returns country and admin1 region summaries without filtering by visitStatus and omits empty regions", async () => {
    const countryRegions = await client.fetchRegionSummaries("COUNTRY", undefined, {
      visitStatus: "VISITED",
    });
    const expectedCountries = new Set(
      DEMO_REGIONS.filter((region) => region.level === "COUNTRY").map((region) => region.code),
    );
    expect(countryRegions.length).toBeGreaterThan(0);
    expect(countryRegions.every((region) => region.totalPlaces > 0)).toBe(true);
    expect(countryRegions.every((region) => expectedCountries.has(region.code))).toBe(true);
    const countryOrder = countryRegions.map((region) => [region.visitedPlaces, region.totalPlaces]);
    expect(countryOrder).toEqual(
      [...countryOrder].sort((a, b) => (b[0] ?? 0) - (a[0] ?? 0) || (b[1] ?? 0) - (a[1] ?? 0)),
    );

    const italy = countryRegions.find((region) => region.code === "IT");
    expect(italy).toBeDefined();
    expect(italy?.unvisitedPlaces).toBeGreaterThan(0);

    const italyAdmin1 = await client.fetchRegionSummaries("ADMIN1", "IT", {});
    expect(italyAdmin1.length).toBeGreaterThan(0);
    expect(italyAdmin1.every((region) => region.countryCode === "IT")).toBe(true);
    expect(italyAdmin1.every((region) => region.totalPlaces > 0)).toBe(true);

    const emptyItalyAdmin1 = await client.fetchRegionSummaries("ADMIN1", "IT", {
      q: "zzznonexistentplace",
    });
    expect(emptyItalyAdmin1).toEqual([]);
  });

  it("serves region dossiers with child drilldown and throws for unknown codes", async () => {
    const italyDossier = await client.fetchRegionDossier("COUNTRY", "IT");
    expect(italyDossier.region.name).toBe("Italy");
    expect(italyDossier.childRegions.length).toBeGreaterThan(0);
    expect(italyDossier.childRegions.every((child) => child.totalPlaces > 0)).toBe(true);

    const firstChild = italyDossier.childRegions[0];
    if (!firstChild) {
      throw new Error("Expected Italy child region");
    }
    const admin1Dossier = await client.fetchRegionDossier("ADMIN1", firstChild.code);
    expect(admin1Dossier.region.code).toBe(firstChild.code);
    expect(admin1Dossier.childRegions).toEqual([]);
    expect(admin1Dossier.places.length).toBe(firstChild.totalPlaces);

    await expect(client.fetchRegionDossier("COUNTRY", "ZZ")).rejects.toThrow();
  });

  it("performs diacritic-insensitive omnibox search across cities, regions, and places", async () => {
    const krakowSearch = await client.fetchUnifiedSearch("Krakow");
    const krakowCity = krakowSearch.results.find(
      (item) => item.kind === "CITY" && item.label === "Kraków",
    );
    expect(krakowCity).toBeDefined();
    expect(krakowCity?.sublabel).toBe("PL");
    expect(krakowCity?.zoom).toBe(10);

    const wawelPlace = krakowSearch.results.find(
      (item) => item.kind === "PLACE" && item.label === "Wawel Royal Castle",
    );
    expect(wawelPlace).toBeDefined();
    expect(wawelPlace?.zoom).toBe(14);

    const italySearch = await client.fetchUnifiedSearch("Italy");
    expect(italySearch.results.some((item) => item.kind === "COUNTRY" && item.id === "IT")).toBe(
      true,
    );
  });

  it("folds special Latin, Turkish, Nordic, and Slavic characters and limits text filter fields", async () => {
    const topkapi = await client.fetchAtlasPlaces({ q: "Topkapi" });
    expect(topkapi.places.some((place) => place.canonicalName === "Topkapı Palace")).toBe(true);

    const wroclaw = await client.fetchAtlasPlaces({ q: "Wroclaw" });
    expect(wroclaw.places.some((place) => place.cityName === "Wrocław")).toBe(true);

    const bySubcategory = await client.fetchAtlasPlaces({ q: "Roman amphitheater" });
    expect(bySubcategory.totalCount).toBe(0);

    const byPersonalNote = await client.fetchAtlasPlaces({ q: "warm travertine light" });
    expect(byPersonalNote.totalCount).toBe(0);

    const byListName = await client.fetchAtlasPlaces({ q: "Mediterranean Classics" });
    expect(byListName.totalCount).toBe(0);
  });

  it("supports single and bulk visit mutations with full undo restoration", async () => {
    const unvisited = await client.fetchAtlasPlaces({ visitStatus: "UNVISITED" });
    const target = unvisited.places[0];
    if (!target) {
      throw new Error("Expected unvisited demo place");
    }

    const patched = await client.patchPlaceVisitStatus(target.id, "VISITED");
    expect(patched.status).toBe("VISITED");
    expect(patched.source).toBe("MANUAL_SINGLE");
    expect(patched.previousState.status).toBe("UNVISITED");

    await client.postRestoreVisitStates([patched.previousState]);
    const restoredList = await client.fetchAtlasPlaces({ q: target.canonicalName });
    const restored = restoredList.places.find((place) => place.id === target.id);
    expect(restored?.visitStatus).toBe("UNVISITED");

    const bulkIds = unvisited.places.slice(0, 2).map((place) => place.id);
    const firstBulkId = bulkIds[0];
    if (!firstBulkId) {
      throw new Error("Expected first bulk id");
    }
    const bulkResult = await client.patchBulkVisitStatus([...bulkIds, firstBulkId], "VISITED");
    expect(bulkResult.updatedCount).toBe(2);
    expect(bulkResult.previousStates).toHaveLength(2);

    const restoredBulk = await client.postRestoreVisitStates(bulkResult.previousStates);
    expect(restoredBulk.restoredCount).toBe(2);
  });

  it("supports category, note, list membership, merge, bulk assign, delete list, and delete place", async () => {
    const all = await client.fetchAtlasPlaces({});
    const place = all.places[0];
    if (!place) {
      throw new Error("Expected demo place");
    }

    const updatedCat = await client.patchPlaceCategory(place.id, "HOTEL", "Boutique hotel");
    expect(updatedCat.category).toBe("HOTEL");
    expect(updatedCat.categorySource).toBe("MANUAL");

    const updatedLists = await client.putPlaceLists(place.id, [
      { listName: "Starred Places", listKind: "CUSTOM" },
      { listName: "Starred Places", listKind: "STARRED" },
    ]);
    expect(updatedLists.memberships).toHaveLength(1);
    expect(updatedLists.memberships[0]?.listKind).toBe("CUSTOM");
    expect(updatedLists.derivedRole).toBe("BACKLOG");

    const updatedNote = await client.patchPlaceNote(place.id, "Custom demo note");
    expect(updatedNote.personalNote).toBe("Custom demo note");

    const bulkAssign = await client.postBulkAssignList({
      placeIds: [place.id],
      targetListName: "Temp Source",
      listKind: "CUSTOM",
      mode: "ADD",
    });
    expect(bulkAssign.assignedCount).toBe(1);

    const reassignSame = await client.postBulkAssignList({
      placeIds: [place.id],
      targetListName: "Temp Source",
      listKind: "CUSTOM",
      mode: "ADD",
    });
    expect(reassignSame.assignedCount).toBe(1);

    const merged = await client.postMergeList({
      sourceListName: "Temp Source",
      targetListName: "Temp Target",
      targetListKind: "CUSTOM",
    });
    expect(merged.movedPlaceCount).toBe(1);

    const deletedList = await client.postDeleteList({
      listName: "Temp Target",
      mode: "REMOVE_LIST_ONLY",
    });
    expect(deletedList.removedMembershipCount).toBe(1);

    const countBeforeDelete = (await client.fetchAtlasPlaces({})).totalCount;
    await client.deletePlace(place.id);
    const countAfterDelete = (await client.fetchAtlasPlaces({})).totalCount;
    expect(countAfterDelete).toBe(countBeforeDelete - 1);
  });

  it("drops non-REVIEW memberships on bulk MOVE without sourceListName and preserves emptied lists", async () => {
    const all = await client.fetchAtlasPlaces({});
    const place = all.places[0];
    if (!place) {
      throw new Error("Expected demo place");
    }

    const stored = await client.putPlaceLists(place.id, [
      { listName: "Ephemeral One", listKind: "CUSTOM" },
      { listName: "Saved Review", listKind: "REVIEW" },
    ]);
    expect(stored.memberships.find((item) => item.listName === "Saved Review")?.listKind).toBe(
      "CUSTOM",
    );

    const moveResult = await client.postBulkAssignList({
      placeIds: [place.id],
      targetListName: "Ephemeral Two",
      listKind: "CUSTOM",
      mode: "MOVE",
    });
    expect(moveResult.assignedCount).toBe(1);
    expect(moveResult.removedCount).toBe(2);

    const afterMove = (await client.fetchAtlasPlaces({ q: place.canonicalName })).places.find(
      (item) => item.id === place.id,
    );
    expect(afterMove?.memberships.map((item) => item.listName).sort()).toEqual(["Ephemeral Two"]);

    const statsAfterMove = await client.fetchAtlasStats();
    const emptiedOne = statsAfterMove.lists.find((list) => list.listName === "Ephemeral One");
    expect(emptiedOne).toEqual({
      listName: "Ephemeral One",
      listKind: "CUSTOM",
      placeCount: 0,
      hidden: false,
    });

    await client.putPlaceLists(place.id, [{ listName: "Ephemeral Three", listKind: "CUSTOM" }]);
    const statsAfterPut = await client.fetchAtlasStats();
    const emptiedTwo = statsAfterPut.lists.find((list) => list.listName === "Ephemeral Two");
    expect(emptiedTwo?.placeCount).toBe(0);

    await client.deletePlace(place.id);
    const statsAfterDelete = await client.fetchAtlasStats();
    const emptiedThree = statsAfterDelete.lists.find((list) => list.listName === "Ephemeral Three");
    expect(emptiedThree).toBeUndefined();
  });

  it("enforces explicit bulk assign semantics, deduplicates ids, and preserves REVIEW and metadata", async () => {
    const sample = (await client.fetchAtlasPlaces({})).places[0];
    if (!sample) {
      throw new Error("Expected demo place");
    }

    const seededClient = createDemoAtlasClient([
      {
        ...sample,
        id: "seed-l1",
        canonicalName: "Seed L1",
        category: "LANDMARK",
        derivedRole: "MUST_SEE",
        memberships: [
          {
            listName: "Starred Places",
            listKind: "STARRED",
            note: "Keep this note",
            tags: "architecture",
            savedAt: "2026-01-01T00:00:00Z",
            sourceUrl: "https://example.com/place",
          },
          { listName: "Review Bucket", listKind: "REVIEW" },
        ],
      },
    ]);

    const bulkOverwrite = await seededClient.postBulkAssignList({
      placeIds: ["seed-l1", "seed-l1"],
      targetListName: "Starred Places",
      mode: "ADD",
    });
    expect(bulkOverwrite.assignedCount).toBe(1);
    expect(bulkOverwrite.listKind).toBe("CUSTOM");

    const afterOverwrite = (await seededClient.fetchAtlasPlaces({ q: "Seed L1" })).places[0];
    expect(afterOverwrite?.derivedRole).toBe("BACKLOG");
    expect(afterOverwrite?.memberships.find((m) => m.listName === "Starred Places")).toMatchObject({
      listKind: "CUSTOM",
      note: "Keep this note",
    });

    const moveWithReviewSource = await seededClient.postBulkAssignList({
      placeIds: ["seed-l1"],
      targetListName: "Custom Target",
      sourceListName: "Review Bucket",
      mode: "MOVE",
    });
    expect(moveWithReviewSource.removedCount).toBe(0);

    const updatedPut = await seededClient.putPlaceLists("seed-l1", [
      { listName: "Starred Places", listKind: "FAVORITE" },
    ]);
    expect(updatedPut.derivedRole).toBe("FAVORITE");
    expect(updatedPut.memberships.find((m) => m.listName === "Starred Places")).toEqual({
      listName: "Starred Places",
      listKind: "FAVORITE",
      note: "Keep this note",
      tags: "architecture",
      savedAt: "2026-01-01T00:00:00Z",
      sourceUrl: "https://example.com/place",
    });
    expect(updatedPut.memberships.find((m) => m.listName === "Review Bucket")).toEqual({
      listName: "Review Bucket",
      listKind: "REVIEW",
    });
  });

  it("ignores VISITED to NEEDS_TRIAGE and re-applies repeated bulk transitions like the backend", async () => {
    const visited = (await client.fetchAtlasPlaces({ visitStatus: "VISITED" })).places[0];
    const unvisited = (await client.fetchAtlasPlaces({ visitStatus: "UNVISITED" })).places[0];
    if (!visited || !unvisited) {
      throw new Error("Expected visited and unvisited demo places");
    }

    const ignoredSingle = await client.patchPlaceVisitStatus(visited.id, "NEEDS_TRIAGE");
    expect(ignoredSingle.status).toBe("VISITED");
    expect(ignoredSingle.previousState.status).toBe("VISITED");
    expect(ignoredSingle.visitCount).toBe(visited.visitCount);

    const ignoredBulk = await client.patchBulkVisitStatus([visited.id], "NEEDS_TRIAGE");
    expect(ignoredBulk).toEqual({ updatedCount: 0, previousStates: [] });

    const firstBulk = await client.patchBulkVisitStatus([unvisited.id], "VISITED");
    expect(firstBulk.updatedCount).toBe(1);
    const repeatBulk = await client.patchBulkVisitStatus([unvisited.id], "VISITED");
    expect(repeatBulk.updatedCount).toBe(1);
    expect(repeatBulk.previousStates[0]?.status).toBe("VISITED");
  });

  it("coerces REVIEW list kinds to CUSTOM on explicit list edits, bulk assign, and merge", async () => {
    const sample = await firstDemoPlace(client);

    const bulk = await client.postBulkAssignList({
      placeIds: [sample.id],
      targetListName: "Explicit Review Bulk",
      listKind: "REVIEW",
      mode: "ADD",
    });
    expect(bulk.listKind).toBe("CUSTOM");

    const merged = await client.postMergeList({
      sourceListName: "Explicit Review Bulk",
      targetListName: "Explicit Review Merge",
      targetListKind: "REVIEW",
    });
    expect(merged.targetListKind).toBe("CUSTOM");

    const moved = await client.fetchAtlasPlaces({ lists: ["Explicit Review Merge"] });
    expect(
      moved.places[0]?.memberships.find((item) => item.listName === "Explicit Review Merge")
        ?.listKind,
    ).toBe("CUSTOM");
  });

  it("rejects blank names, invalid colors, same-name merges, oversized notes, and unknown places", async () => {
    const sample = await firstDemoPlace(client);

    await expect(client.putListPreference({ listName: "  " })).rejects.toThrow();
    await expect(
      client.putListPreference({ listName: "Bad Color", colorHex: "red" }),
    ).rejects.toThrow();
    await expect(
      client.putListPreference({ listName: "Trimmed Color", colorHex: " #A1B2C3 " }),
    ).resolves.toEqual({ listName: "Trimmed Color", hidden: false, colorHex: "#A1B2C3" });

    await expect(client.putPlaceLists(sample.id, [{ listName: " " }])).rejects.toThrow();
    await expect(
      client.postMergeList({ sourceListName: "Same", targetListName: "Same" }),
    ).rejects.toThrow();
    await expect(client.patchPlaceNote(sample.id, "x".repeat(2001))).rejects.toThrow();
    await expect(client.deletePlace("missing-demo-place")).rejects.toThrow();
  });

  it("reports deleted places as removed memberships for DELETE_PLACES", async () => {
    const sample = await firstDemoPlace(client);
    const seededClient = createDemoAtlasClient([
      {
        ...sample,
        id: "del-1",
        memberships: [{ listName: "Scratch List", listKind: "CUSTOM" }],
      },
      {
        ...sample,
        id: "del-2",
        canonicalName: "Del Two",
        memberships: [{ listName: "Scratch List", listKind: "CUSTOM" }],
      },
    ]);

    const deleted = await seededClient.postDeleteList({
      listName: "Scratch List",
      mode: "DELETE_PLACES",
    });
    expect(deleted).toEqual({
      listName: "Scratch List",
      mode: "DELETE_PLACES",
      deletedPlaceCount: 2,
      removedMembershipCount: 2,
    });
    expect((await seededClient.fetchAtlasPlaces({})).totalCount).toBe(0);
  });

  it("excludes Antarctic and unmapped countries from visited land area", async () => {
    const sample = await firstDemoPlace(client);
    const seededClient = createDemoAtlasClient([
      {
        ...sample,
        id: "aq-1",
        countryCode: "AQ",
        admin1Code: "AQ-00",
        visitStatus: "VISITED",
        memberships: [],
      },
    ]);

    const stats = await seededClient.fetchAtlasStats();
    expect(stats.visitedCountries).toBe(1);
    expect(stats.earthLandCoverage.countryVisitedAreaKm2).toBe(0);
    expect(stats.earthLandCoverage.admin1VisitedAreaKm2).toBe(0);
    expect(stats.earthLandCoverage.countryVisitedRatio).toBe(0);
  });

  it("ranks city search results by prefix match then population", async () => {
    const saResults = (await client.fetchUnifiedSearch("sa")).results
      .filter((item) => item.kind === "CITY")
      .map((item) => item.label);
    expect(saResults).toEqual(["Santiago", "Sapporo", "Samarkand", "Santorini", "Osaka", "Warsaw"]);
  });

  it("merges STARRED into CUSTOM using target list kind and preserves source notes", async () => {
    const starredPlace = (await client.fetchAtlasPlaces({ lists: ["Starred Places"] })).places[0];
    if (!starredPlace) {
      throw new Error("Expected starred demo place");
    }

    const seededClient = createDemoAtlasClient([
      {
        ...starredPlace,
        id: "seed-1",
        memberships: [{ listName: "Starred Places", listKind: "STARRED", note: "Source tip" }],
        derivedRole: "MUST_SEE",
      },
      {
        ...starredPlace,
        id: "seed-2",
        canonicalName: "Seed Two",
        memberships: [
          { listName: "Starred Places", listKind: "STARRED", note: "Ignored fallback" },
          { listName: "Merged Custom", listKind: "CUSTOM", note: "Existing target note" },
        ],
        derivedRole: "MUST_SEE",
      },
    ]);

    const merged = await seededClient.postMergeList({
      sourceListName: "Starred Places",
      targetListName: "Merged Custom",
      targetListKind: "CUSTOM",
    });
    expect(merged.targetListKind).toBe("CUSTOM");
    expect(merged.movedPlaceCount).toBe(2);

    const after = (await seededClient.fetchAtlasPlaces({})).places;
    const first = after.find((item) => item.id === "seed-1");
    expect(first?.memberships).toEqual([
      { listName: "Merged Custom", listKind: "CUSTOM", note: "Source tip" },
    ]);
    expect(first?.derivedRole).toBe("BACKLOG");

    const second = after.find((item) => item.id === "seed-2");
    expect(second?.memberships).toEqual([
      { listName: "Merged Custom", listKind: "CUSTOM", note: "Existing target note" },
    ]);
    expect(second?.derivedRole).toBe("BACKLOG");
  });
});
