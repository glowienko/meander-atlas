import { describe, expect, it } from "vitest";
import type { AccountListFacetView } from "../../api/client";
import { fallbackListColor } from "./atlasPalette";
import { listFilterOptions, visibleListFacets } from "./listFilters";

const FACETS: readonly AccountListFacetView[] = [
  {
    accountLabel: "personal",
    listName: "Starred",
    listKind: "STARRED",
    placeCount: 3,
    colorHex: "#214C5A",
    hidden: false,
  },
  {
    accountLabel: "personal",
    listName: "Ulubione",
    listKind: "FAVORITE",
    placeCount: 2,
    hidden: false,
  },
  {
    accountLabel: "personal",
    listName: "Secret Plans",
    listKind: "CUSTOM",
    placeCount: 1,
    hidden: true,
  },
  {
    accountLabel: "secondary",
    listName: "Starred",
    listKind: "STARRED",
    placeCount: 5,
    hidden: false,
  },
];

describe("list filter options", () => {
  it("omits hidden lists while keeping them restorable from preferences data", () => {
    expect(visibleListFacets(FACETS).map((facet) => facet.listName)).not.toContain("Secret Plans");
    expect(listFilterOptions(FACETS).map((option) => option.value)).toEqual([
      "Starred",
      "Ulubione",
    ]);
    expect(FACETS.map((facet) => facet.listName)).toContain("Secret Plans");
  });

  it("merges duplicate list names and keeps the largest count and stored color", () => {
    const [starred] = listFilterOptions(FACETS);
    expect(starred).toMatchObject({ value: "Starred", label: "Starred", count: 5 });
    expect(starred?.color).toBe("#214C5A");
  });

  it("uses the stored preference color and falls back deterministically", () => {
    const options = listFilterOptions(FACETS);
    expect(options[0]?.color).toBe("#214C5A");
    expect(options[1]?.color).toBe(fallbackListColor("personal", "Ulubione"));
  });
});
