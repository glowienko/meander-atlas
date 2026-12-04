import { describe, expect, it } from "vitest";
import type { AtlasPlaceView, ListFacetView } from "../../api/client";
import {
  CATEGORY_COLORS,
  FAVORITE_RING,
  fallbackListColor,
  MUST_SEE_RING,
  PAPER,
  STATUS_COLORS,
} from "./atlasPalette";
import { orderedListMemberships, pinPaint, toListPreferences } from "./pinColors";

const PLACE: AtlasPlaceView = {
  id: "11111111-1111-1111-1111-111111111111",
  canonicalName: "Wawel Royal Castle",
  lat: 50.054,
  lng: 19.935,
  category: "LANDMARK",
  subcategory: "castle",
  categorySource: "HEURISTIC",
  coordSource: "TAKEOUT",
  derivedRole: "MUST_SEE",
  visitStatus: "UNVISITED",
  visitCount: 0,
  countryCode: "PL",
  cityName: "Krakow",
  memberships: [],
};

function facet(
  listName: string,
  listKind: ListFacetView["listKind"],
  overrides: Partial<ListFacetView> = {},
): ListFacetView {
  return { listName, listKind, placeCount: 1, hidden: false, ...overrides };
}

function preferences(...facets: ListFacetView[]) {
  return toListPreferences(facets);
}

describe("list pin colors", () => {
  it("orders memberships by list kind then list name and picks primary plus secondary", () => {
    const place: AtlasPlaceView = {
      ...PLACE,
      memberships: [
        { listName: "Alpha", listKind: "CUSTOM" },
        { listName: "Zeta", listKind: "STARRED" },
        { listName: "Beta", listKind: "WANT_TO_GO" },
      ],
    };
    const prefs = preferences(
      facet("Alpha", "CUSTOM"),
      facet("Beta", "WANT_TO_GO"),
      facet("Zeta", "STARRED"),
    );

    expect(orderedListMemberships(place, prefs).map((item) => item.listName)).toEqual([
      "Zeta",
      "Beta",
      "Alpha",
    ]);
    const paint = pinPaint(place, "list", prefs);
    expect(paint.fill).toBe(fallbackListColor("Zeta"));
    expect(paint.ring).toBe(fallbackListColor("Beta"));
    expect(paint.strokeWidth).toBe(2.5);
  });

  it("breaks list kind ties by list name so the order is stable", () => {
    const place: AtlasPlaceView = {
      ...PLACE,
      memberships: [
        { listName: "Starred B", listKind: "STARRED" },
        { listName: "Starred A", listKind: "STARRED" },
      ],
    };
    const prefs = preferences(facet("Starred A", "STARRED"), facet("Starred B", "STARRED"));

    expect(orderedListMemberships(place, prefs)[0]?.listName).toBe("Starred A");
  });

  it("ignores hidden lists and falls back to status coloring when nothing is visible", () => {
    const place: AtlasPlaceView = {
      ...PLACE,
      visitStatus: "VISITED",
      memberships: [
        { listName: "Secret", listKind: "STARRED" },
        { listName: "Open", listKind: "CUSTOM" },
      ],
    };
    const prefs = preferences(
      facet("Secret", "STARRED", { hidden: true, colorHex: "#214C5A" }),
      facet("Open", "CUSTOM"),
    );

    const paint = pinPaint(place, "list", prefs);
    expect(paint.fill).toBe(fallbackListColor("Open"));
    expect(paint.ring).toBe(PAPER);
    expect(paint.strokeWidth).toBe(1.5);

    const hiddenOnlyPlace: AtlasPlaceView = {
      ...place,
      memberships: [{ listName: "Secret", listKind: "STARRED" }],
    };
    const onlyHidden = preferences(
      facet("Secret", "STARRED", { hidden: true, colorHex: "#214C5A" }),
    );
    expect(pinPaint(hiddenOnlyPlace, "list", onlyHidden)).toEqual({
      fill: STATUS_COLORS.VISITED,
      ring: PAPER,
      strokeWidth: 1.5,
    });
  });

  it("dedupes memberships by list name only", () => {
    const place: AtlasPlaceView = {
      ...PLACE,
      memberships: [
        { listName: "Starred", listKind: "STARRED", note: "first" },
        { listName: "Starred", listKind: "STARRED", note: "second" },
        { listName: "Ulubione", listKind: "FAVORITE" },
      ],
    };
    const prefs = preferences(facet("Starred", "STARRED"), facet("Ulubione", "FAVORITE"));

    const ordered = orderedListMemberships(place, prefs);
    expect(ordered.map((item) => item.listName)).toEqual(["Starred", "Ulubione"]);
    expect(ordered).toHaveLength(2);
  });

  it("uses preference colors for fill and secondary ring", () => {
    const place: AtlasPlaceView = {
      ...PLACE,
      memberships: [
        { listName: "Starred", listKind: "STARRED" },
        { listName: "Ulubione", listKind: "FAVORITE" },
      ],
    };
    const prefs = preferences(
      facet("Starred", "STARRED", { colorHex: "#214C5A" }),
      facet("Ulubione", "FAVORITE", { colorHex: "#8c3b5a" }),
    );

    expect(pinPaint(place, "list", prefs)).toEqual({
      fill: "#214C5A",
      ring: "#8c3b5a",
      strokeWidth: 2.5,
    });
    expect(prefs.get("Starred")?.colorHex).toBe("#214C5A");
  });

  it("keeps status and category modes on their existing role semantics", () => {
    const statusPaint = pinPaint(PLACE, "status", new Map());
    expect(statusPaint).toEqual({
      fill: STATUS_COLORS.UNVISITED,
      ring: MUST_SEE_RING,
      strokeWidth: 2.5,
    });

    const categoryPaint = pinPaint({ ...PLACE, derivedRole: "FAVORITE" }, "category", new Map());
    expect(categoryPaint).toEqual({
      fill: CATEGORY_COLORS.LANDMARK,
      ring: FAVORITE_RING,
      strokeWidth: 2,
    });
    expect(CATEGORY_COLORS.LANDMARK).not.toBe(CATEGORY_COLORS.MUSEUM);
  });
});
