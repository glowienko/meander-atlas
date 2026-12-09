import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { CategoryStatView, ListFacetView } from "../../../api/client";
import type { AtlasViewState } from "../state/viewState";
import { defaultAtlasViewState } from "../state/viewState";
import { AtlasFilterBar } from "./AtlasFilterBar";

const CATEGORY_STATS: readonly CategoryStatView[] = [
  { category: "MUSEUM", totalCount: 4, visitedCount: 1 },
  { category: "LANDMARK", totalCount: 2, visitedCount: 2 },
];

const LIST_FACETS: readonly ListFacetView[] = [
  {
    listName: "Starred",
    listKind: "STARRED",
    placeCount: 3,
    colorHex: "#214C5A",
    hidden: false,
  },
  {
    listName: "Secret Plans",
    listKind: "CUSTOM",
    placeCount: 1,
    hidden: true,
  },
];

function renderFilterBar(
  overrides: Partial<AtlasViewState> = {},
  onFitFiltered?: () => void,
  onBulkEditFiltered?: () => void,
  totalCount = 5,
) {
  const onChange = vi.fn();
  const onUpdatePreference = vi.fn();
  const onMergeList = vi.fn();
  const onDeleteList = vi.fn();
  const viewState: AtlasViewState = { ...defaultAtlasViewState(), ...overrides };
  const view = render(
    <AtlasFilterBar
      viewState={viewState}
      lists={LIST_FACETS}
      categoryStats={CATEGORY_STATS}
      totalCount={totalCount}
      isSavingPreferences={false}
      onChange={onChange}
      onUpdatePreference={onUpdatePreference}
      onMergeList={onMergeList}
      onDeleteList={onDeleteList}
      onClear={vi.fn()}
      onFitFiltered={onFitFiltered}
      onBulkEditFiltered={onBulkEditFiltered}
    />,
  );
  return { onChange, onUpdatePreference, onMergeList, onDeleteList, view };
}

function openPopover(testId: string) {
  const trigger = screen.getByTestId(testId);
  fireEvent.click(trigger);
  return { trigger, popover: screen.getByTestId(`${testId}-popover`) };
}

describe("AtlasFilterBar multi-select popovers", () => {
  it("selects and accumulates categories through checkbox options with counts", () => {
    const { onChange, view } = renderFilterBar({ categories: ["LANDMARK"] });
    const { trigger, popover } = openPopover("filter-category");

    expect(trigger).toHaveAttribute("aria-expanded", "true");
    const museum = within(popover).getByTestId("filter-category-option-MUSEUM");
    expect(museum).toHaveTextContent("Museums");
    expect(museum).toHaveTextContent("4");

    fireEvent.click(within(museum).getByRole("checkbox"));
    expect(onChange).toHaveBeenCalledWith(
      expect.objectContaining({ categories: ["LANDMARK", "MUSEUM"] }),
    );

    view.rerender(
      <AtlasFilterBar
        viewState={{ ...defaultAtlasViewState(), categories: ["LANDMARK", "MUSEUM"] }}
        lists={LIST_FACETS}
        categoryStats={CATEGORY_STATS}
        totalCount={5}
        isSavingPreferences={false}
        onChange={onChange}
        onUpdatePreference={vi.fn()}
        onClear={vi.fn()}
      />,
    );
    const categoryTrigger = screen.getByTestId("filter-category");
    expect(categoryTrigger).toHaveTextContent("Landmarks +1");
    expect(categoryTrigger).toHaveAttribute("aria-label", "Filter by category: Landmarks, Museums");
    expect(categoryTrigger).toHaveAttribute("title", "Landmarks, Museums");
  });

  it("toggles the color-by mode", () => {
    const { onChange } = renderFilterBar();

    fireEvent.click(screen.getByTestId("color-by-list"));
    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ colorBy: "list" }));
    expect(screen.getByTestId("color-by-status")).toHaveAttribute("aria-pressed", "true");

    fireEvent.click(screen.getByTestId("color-by-category"));
    expect(onChange).toHaveBeenLastCalledWith(expect.objectContaining({ colorBy: "category" }));
  });

  it("edits list colors and visibility, including hidden lists", () => {
    const { onUpdatePreference } = renderFilterBar();

    fireEvent.click(screen.getByTestId("list-preferences-button"));
    const panel = screen.getByTestId("list-preferences-panel");
    expect(within(panel).getByTestId("preference-row-Secret Plans")).toBeVisible();

    fireEvent.click(within(panel).getByTestId("preference-color-Starred-C2185B"));
    expect(onUpdatePreference).toHaveBeenCalledWith(
      expect.objectContaining({
        listName: "Starred",
        colorHex: "#C2185B",
        hidden: false,
      }),
    );

    fireEvent.click(within(panel).getByTestId("preference-hidden-Secret Plans"));
    expect(onUpdatePreference).toHaveBeenLastCalledWith(
      expect.objectContaining({
        listName: "Secret Plans",
        hidden: false,
      }),
    );

    fireEvent.click(within(panel).getByTestId("preference-reset-Starred"));
    expect(onUpdatePreference).toHaveBeenLastCalledWith(
      expect.objectContaining({ listName: "Starred", colorHex: "" }),
    );
  });

  it("deselects, clears, and closes on Escape or outside pointer", () => {
    const { onChange } = renderFilterBar({ categories: ["MUSEUM"] });

    let { popover, trigger } = openPopover("filter-category");
    const museum = within(popover).getByTestId("filter-category-option-MUSEUM");
    fireEvent.click(within(museum).getByRole("checkbox"));
    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ categories: [] }));

    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByTestId("filter-category-popover")).not.toBeInTheDocument();
    expect(trigger).toHaveAttribute("aria-expanded", "false");

    ({ popover, trigger } = openPopover("filter-category"));
    fireEvent.click(within(popover).getByTestId("filter-category-clear"));
    expect(onChange).toHaveBeenLastCalledWith(expect.objectContaining({ categories: [] }));

    fireEvent.pointerDown(document.body);
    expect(screen.queryByTestId("filter-category-popover")).not.toBeInTheDocument();
    expect(trigger).toHaveAttribute("aria-expanded", "false");
  });

  it("omits hidden lists and shows list counts and preference colors", () => {
    renderFilterBar();
    const { popover } = openPopover("filter-list");

    expect(within(popover).queryByTestId("filter-list-option-Secret Plans")).toBeNull();
    const starred = within(popover).getByTestId("filter-list-option-Starred");
    expect(starred).toHaveTextContent("Starred");
    expect(starred).toHaveTextContent("3");
    const swatch = starred.querySelector("span[aria-hidden='true']");
    expect(swatch).toHaveStyle({ backgroundColor: "#214C5A" });
  });

  it("reports selected lists to the view state", () => {
    const { onChange } = renderFilterBar();
    const { popover } = openPopover("filter-list");

    const starred = within(popover).getByTestId("filter-list-option-Starred");
    fireEvent.click(within(starred).getByRole("checkbox"));
    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ lists: ["Starred"] }));
  });

  it("restores focus to the trigger when Escape closes a popover", () => {
    renderFilterBar();
    const popoverTestIds: Readonly<Record<string, string>> = {
      "filter-category": "filter-category-popover",
      "filter-list": "filter-list-popover",
      "list-preferences-button": "list-preferences-panel",
    };
    for (const [triggerId, popoverId] of Object.entries(popoverTestIds)) {
      const trigger = screen.getByTestId(triggerId);
      trigger.focus();
      fireEvent.click(trigger);
      expect(screen.getByTestId(popoverId)).toBeInTheDocument();

      fireEvent.keyDown(document, { key: "Escape" });
      expect(screen.queryByTestId(popoverId)).not.toBeInTheDocument();
      expect(document.activeElement).toBe(trigger);
    }
  });

  it("shows Show on map and Bulk edit buttons when filters are active", () => {
    const onFitFiltered = vi.fn();
    const onBulkEditFiltered = vi.fn();
    renderFilterBar({}, onFitFiltered, onBulkEditFiltered);
    expect(screen.queryByTestId("fit-filtered-button")).not.toBeInTheDocument();
    expect(screen.queryByTestId("bulk-filtered-button")).not.toBeInTheDocument();

    renderFilterBar({ q: "mostar" }, onFitFiltered, onBulkEditFiltered);
    fireEvent.click(screen.getByTestId("fit-filtered-button"));
    fireEvent.click(screen.getByTestId("bulk-filtered-button"));
    expect(onFitFiltered).toHaveBeenCalledTimes(1);
    expect(onBulkEditFiltered).toHaveBeenCalledTimes(1);
  });

  it("merges lists and deletes lists with both remove-only and delete-places modes", () => {
    const { onMergeList, onDeleteList } = renderFilterBar();

    fireEvent.click(screen.getByTestId("list-preferences-button"));
    const panel = screen.getByTestId("list-preferences-panel");

    fireEvent.click(within(panel).getByTestId("preference-merge-Starred"));
    fireEvent.change(within(panel).getByTestId("preference-merge-new-Starred"), {
      target: { value: "Logistics" },
    });
    fireEvent.click(within(panel).getByTestId("preference-merge-submit-Starred"));
    expect(onMergeList).toHaveBeenCalledWith({
      sourceListName: "Starred",
      targetListName: "Logistics",
    });

    fireEvent.click(within(panel).getByTestId("preference-delete-Starred"));
    fireEvent.click(within(panel).getByTestId("preference-delete-only-Starred"));
    expect(onDeleteList).toHaveBeenCalledWith({
      listName: "Starred",
      mode: "REMOVE_LIST_ONLY",
    });

    fireEvent.click(within(panel).getByTestId("preference-delete-Secret Plans"));
    fireEvent.click(within(panel).getByTestId("preference-delete-places-Secret Plans"));
    expect(onDeleteList).toHaveBeenLastCalledWith({
      listName: "Secret Plans",
      mode: "DELETE_PLACES",
    });
  });

  it("renders total pin count badge and updates visit status filter", () => {
    const { onChange } = renderFilterBar({}, undefined, undefined, 12);

    expect(screen.getByTestId("places-count-badge")).toHaveTextContent("12 pins");
    fireEvent.change(screen.getByTestId("filter-status"), { target: { value: "VISITED" } });
    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ visitStatus: "VISITED" }));
  });
});
