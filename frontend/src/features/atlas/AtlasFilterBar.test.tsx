import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { AccountListFacetView, CategoryStatView } from "../../api/client";
import { AtlasFilterBar } from "./AtlasFilterBar";
import type { AtlasViewState } from "./viewState";
import { defaultAtlasViewState } from "./viewState";

const CATEGORY_STATS: readonly CategoryStatView[] = [
  { category: "MUSEUM", totalCount: 4, visitedCount: 1 },
  { category: "LANDMARK", totalCount: 2, visitedCount: 2 },
];

const ACCOUNT_LISTS: readonly AccountListFacetView[] = [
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
    listName: "Secret Plans",
    listKind: "CUSTOM",
    placeCount: 1,
    hidden: true,
  },
];

function renderFilterBar(overrides: Partial<AtlasViewState> = {}) {
  const onChange = vi.fn();
  const viewState: AtlasViewState = { ...defaultAtlasViewState(), ...overrides };
  const view = render(
    <AtlasFilterBar
      viewState={viewState}
      accountLists={ACCOUNT_LISTS}
      categoryStats={CATEGORY_STATS}
      totalCount={5}
      onChange={onChange}
      onClear={vi.fn()}
    />,
  );
  return { onChange, view };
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
        accountLists={ACCOUNT_LISTS}
        categoryStats={CATEGORY_STATS}
        totalCount={5}
        onChange={onChange}
        onClear={vi.fn()}
      />,
    );
    expect(screen.getByTestId("filter-category")).toHaveTextContent("2 selected");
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
});
