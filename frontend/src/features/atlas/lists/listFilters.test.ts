import { describe, expect, it } from "vitest";
import type { ListFacetView } from "../../../api/client";
import { fallbackListColor } from "../map/atlasPalette";
import { filterableListFacets, listFilterOptions, visibleListFacets } from "./listFilters";

const FACETS: readonly ListFacetView[] = [
  {
    listName: "Starred",
    listKind: "STARRED",
    placeCount: 3,
    colorHex: "#214C5A",
    hidden: false,
  },
  {
    listName: "Ulubione",
    listKind: "FAVORITE",
    placeCount: 2,
    hidden: false,
  },
  {
    listName: "Secret Plans",
    listKind: "CUSTOM",
    placeCount: 1,
    hidden: true,
  },
  {
    listName: "Emptied by merge",
    listKind: "CUSTOM",
    placeCount: 0,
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

  it("omits emptied lists from the filter while keeping them in the facets", () => {
    expect(listFilterOptions(FACETS).map((option) => option.value)).not.toContain(
      "Emptied by merge",
    );
    expect(FACETS.map((facet) => facet.listName)).toContain("Emptied by merge");
  });

  it("treats hidden and emptied lists as not filterable", () => {
    expect(filterableListFacets(FACETS).map((facet) => facet.listName)).toEqual([
      "Starred",
      "Ulubione",
    ]);
    expect(filterableListFacets(FACETS).map((facet) => facet.listName)).not.toContain(
      "Secret Plans",
    );
  });

  it("maps one option per list name without merging rows", () => {
    const options = listFilterOptions(FACETS);

    expect(options).toHaveLength(2);
    expect(options.map((option) => option.label)).toEqual(["Starred", "Ulubione"]);
    expect(options[0]).toMatchObject({ value: "Starred", count: 3 });
    expect(options[1]).toMatchObject({ value: "Ulubione", count: 2 });
  });

  it("uses the stored preference color and falls back deterministically per list name", () => {
    const options = listFilterOptions(FACETS);
    expect(options[0]?.color).toBe("#214C5A");
    expect(options[1]?.color).toBe(fallbackListColor("Ulubione"));
  });
});
