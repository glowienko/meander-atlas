import { beforeEach, describe, expect, it } from "vitest";
import { DEMO_REGIONS, EARTH_LAND_AREA_KM2 } from "../demo/demoRegions";
import { createDemoAtlasClient, type DemoAtlasClient } from "./demoClient";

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
    expect(clearedPref.hidden).toBe(true);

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
    expect(stats.topSubcategories.length).toBeLessThanOrEqual(8);

    const archived = stats.lists.find((list) => list.listName === "Archived Wish List");
    expect(archived).toBeDefined();
    expect(archived?.placeCount).toBe(0);
    expect(archived?.hidden).toBe(true);
  });

  it("returns country and admin1 region summaries without filtering by visitStatus", async () => {
    const countryRegions = await client.fetchRegionSummaries("COUNTRY", undefined, {
      visitStatus: "VISITED",
    });
    const expectedCountryCount = DEMO_REGIONS.filter((region) => region.level === "COUNTRY").length;
    expect(countryRegions).toHaveLength(expectedCountryCount);

    const italy = countryRegions.find((region) => region.code === "IT");
    expect(italy).toBeDefined();
    expect(italy?.unvisitedPlaces).toBeGreaterThan(0);

    const italyAdmin1 = await client.fetchRegionSummaries("ADMIN1", "IT", {});
    expect(italyAdmin1.length).toBeGreaterThan(50);
    expect(italyAdmin1.every((region) => region.countryCode === "IT")).toBe(true);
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
    expect(
      krakowSearch.results.some((item) => item.kind === "CITY" && item.label === "Kraków"),
    ).toBe(true);
    expect(
      krakowSearch.results.some(
        (item) => item.kind === "PLACE" && item.label === "Wawel Royal Castle",
      ),
    ).toBe(true);

    const italySearch = await client.fetchUnifiedSearch("Italy");
    expect(italySearch.results.some((item) => item.kind === "COUNTRY" && item.id === "IT")).toBe(
      true,
    );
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
    const bulkResult = await client.patchBulkVisitStatus(bulkIds, "VISITED");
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
    expect(updatedLists.memberships[0]?.listKind).toBe("STARRED");
    expect(updatedLists.derivedRole).toBe("PREFERRED_HOTEL");

    const updatedNote = await client.patchPlaceNote(place.id, "Custom demo note");
    expect(updatedNote.personalNote).toBe("Custom demo note");

    const bulkAssign = await client.postBulkAssignList({
      placeIds: [place.id],
      targetListName: "Temp Source",
      listKind: "CUSTOM",
      mode: "ADD",
    });
    expect(bulkAssign.assignedCount).toBe(1);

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
});
