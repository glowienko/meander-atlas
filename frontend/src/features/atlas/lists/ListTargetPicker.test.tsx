import { act, renderHook } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { ListFacetView } from "../../../api/client";
import { useListTargetPicker } from "./ListTargetPicker";

const CREATE_NEW = "__CREATE_NEW__";

function facet(listName: string): ListFacetView {
  return { listName, listKind: "CUSTOM", placeCount: 1, hidden: false };
}

describe("useListTargetPicker", () => {
  it("falls back to the create option when the selected list disappears", () => {
    const lists = [facet("Alpha"), facet("Beta")];
    const { result, rerender } = renderHook(
      ({ current }) => useListTargetPicker(current, "+ New list..."),
      { initialProps: { current: lists } },
    );

    act(() => result.current.selectList("Alpha"));
    expect(result.current.selectValue).toBe("Alpha");
    expect(result.current.creatingNew).toBe(false);

    rerender({ current: [facet("Beta")] });
    expect(result.current.selectValue).toBe(CREATE_NEW);
    expect(result.current.creatingNew).toBe(true);
    expect(result.current.target.listName).toBe("");
  });

  it("falls back to the first remaining list in merge mode", () => {
    const lists = [facet("Alpha"), facet("Beta")];
    const { result, rerender } = renderHook(
      ({ current }) => useListTargetPicker(current, undefined, false),
      { initialProps: { current: lists } },
    );

    act(() => result.current.selectList("Alpha"));

    rerender({ current: [facet("Beta")] });
    expect(result.current.selectValue).toBe("Beta");
    expect(result.current.target.listName).toBe("Beta");
  });

  it("resolves the selected list kind and treats typed new names as custom", () => {
    const lists: ListFacetView[] = [
      { listName: "Starred", listKind: "STARRED", placeCount: 2, hidden: false },
    ];
    const { result } = renderHook(() => useListTargetPicker(lists, "+ New list..."));

    act(() => result.current.selectList("Starred"));
    expect(result.current.target).toEqual({ listName: "Starred", listKind: "STARRED" });

    act(() => result.current.typeNewName("Fresh"));
    expect(result.current.target).toEqual({ listName: "Starred", listKind: "STARRED" });

    act(() => result.current.selectList(CREATE_NEW));
    expect(result.current.creatingNew).toBe(true);
    expect(result.current.target).toEqual({ listName: "Fresh", listKind: "CUSTOM" });

    act(() => result.current.typeNewName("Weekend"));
    expect(result.current.target).toEqual({ listName: "Weekend", listKind: "CUSTOM" });
  });
});
