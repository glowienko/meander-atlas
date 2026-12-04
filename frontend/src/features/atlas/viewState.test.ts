import { describe, expect, it } from "vitest";
import {
  clearAtlasFilters,
  defaultAtlasViewState,
  hasActiveFilters,
  readAtlasViewState,
  writeAtlasViewState,
} from "./viewState";

describe("atlas view state", () => {
  it("reads repeated category and list params, ignoring unknown values", () => {
    const state = readAtlasViewState(
      "?category=MUSEUM&category=LANDMARK&category=NOT_A_CATEGORY&list=Starred&list=%20Ulubione%20&list=",
    );

    expect(state.categories).toEqual(["MUSEUM", "LANDMARK"]);
    expect(state.lists).toEqual(["Starred", "Ulubione"]);
  });

  it("keeps legacy single-value URLs working and dedupes repeated values", () => {
    const legacy = readAtlasViewState("?category=RESTAURANT&list=Starred");

    expect(legacy.categories).toEqual(["RESTAURANT"]);
    expect(legacy.lists).toEqual(["Starred"]);
    expect(readAtlasViewState("?category=MUSEUM&category=MUSEUM").categories).toEqual(["MUSEUM"]);
  });

  it("writes one param per selection and preserves unknown params", () => {
    const search = writeAtlasViewState(
      {
        ...defaultAtlasViewState(),
        categories: ["MUSEUM", "LANDMARK"],
        lists: ["Starred", "Ulubione"],
      },
      "?keep=1&category=RESTAURANT&list=Old",
    );
    const params = new URLSearchParams(search);

    expect(params.getAll("category")).toEqual(["MUSEUM", "LANDMARK"]);
    expect(params.getAll("list")).toEqual(["Starred", "Ulubione"]);
    expect(params.get("keep")).toBe("1");
  });

  it("round-trips the color-by mode and keeps status as the clean default", () => {
    expect(readAtlasViewState("?colorBy=list").colorBy).toBe("list");
    expect(readAtlasViewState("?colorBy=category").colorBy).toBe("category");
    expect(readAtlasViewState("?colorBy=bogus").colorBy).toBe("status");
    expect(writeAtlasViewState({ ...defaultAtlasViewState(), colorBy: "list" }, "")).toBe(
      "?colorBy=list",
    );
    expect(writeAtlasViewState(defaultAtlasViewState(), "?colorBy=category")).toBe("");
  });

  it("clears every array filter", () => {
    const filtered = {
      ...defaultAtlasViewState(),
      q: "museum",
      visitStatus: "VISITED" as const,
      derivedRole: "MUST_SEE" as const,
      categories: ["MUSEUM" as const],
      lists: ["Starred"],
    };

    expect(hasActiveFilters(filtered)).toBe(true);
    const cleared = clearAtlasFilters(filtered);

    expect(cleared.categories).toEqual([]);
    expect(cleared.lists).toEqual([]);
    expect(hasActiveFilters(cleared)).toBe(false);
    expect(writeAtlasViewState(cleared, "?category=MUSEUM&list=Starred")).toBe("");
  });

  it("drops a legacy account query param without reading it", () => {
    const state = readAtlasViewState("?account=legacy&list=Starred");

    expect(state.lists).toEqual(["Starred"]);
    expect(defaultAtlasViewState()).not.toHaveProperty("account");
    expect(writeAtlasViewState(state, "?account=legacy&list=Starred")).toBe("?list=Starred");
  });
});
