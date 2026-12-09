import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { AtlasPlaceView } from "../../../api/client";
import { SAMPLE_PLACE, SECOND_PLACE } from "../../../test/atlasFixtures";
import { ListAssignActionBar } from "../lists/ListAssignActionBar";
import { PlaceSelectionDialog } from "./PlaceSelectionDialog";

describe("PlaceSelectionDialog", () => {
  it("wires ListAssignActionBar secondary actions for list creation and move", () => {
    const onAssign = vi.fn();
    const listFacets = [
      {
        listName: "Want to go",
        listKind: "WANT_TO_GO" as const,
        placeCount: 2,
        hidden: false,
      },
    ];
    render(
      <PlaceSelectionDialog
        title="Selected area (2 places)"
        places={[SAMPLE_PLACE, SECOND_PLACE]}
        isSubmitting={false}
        onClose={vi.fn()}
        onMarkVisited={vi.fn()}
        onMarkUnvisited={vi.fn()}
        secondaryActions={(selectedPlaceIds) => (
          <ListAssignActionBar
            selectedPlaceIds={selectedPlaceIds}
            lists={listFacets}
            defaultSourceList="Want to go"
            isSubmitting={false}
            onAssign={onAssign}
          />
        )}
      />,
    );

    fireEvent.click(screen.getByTestId("bulk-list-mode-move"));
    fireEvent.change(screen.getByTestId("bulk-list-new-name"), {
      target: { value: "Summer Trip" },
    });
    fireEvent.click(screen.getByTestId("bulk-list-apply-button"));

    expect(onAssign).toHaveBeenCalledWith({
      placeIds: [SAMPLE_PLACE.id, SECOND_PLACE.id],
      targetListName: "Summer Trip",
      listKind: "CUSTOM",
      mode: "MOVE",
      sourceListName: "Want to go",
    });
  });

  it("allows unchecking single places and submits the remaining IDs", () => {
    const onConfirm = vi.fn();
    render(
      <PlaceSelectionDialog
        title="Mark Krakow places visited"
        places={[SAMPLE_PLACE, SECOND_PLACE]}
        isSubmitting={false}
        onClose={vi.fn()}
        onMarkVisited={onConfirm}
        onMarkUnvisited={vi.fn()}
      />,
    );

    const checkboxes = screen.getAllByRole("checkbox");
    expect(checkboxes).toHaveLength(2);
    const secondCheckbox = checkboxes[1];
    expect(secondCheckbox).toBeDefined();
    if (secondCheckbox) {
      fireEvent.click(secondCheckbox);
    }

    fireEvent.click(screen.getByTestId("confirm-bulk-visit-button"));
    expect(onConfirm).toHaveBeenCalledWith([SAMPLE_PLACE.id]);
  });

  it("supports visited and unvisited actions, filtering, and disable guards", () => {
    const visitedPlace: AtlasPlaceView = {
      ...SECOND_PLACE,
      visitStatus: "VISITED",
      visitCount: 1,
    };
    const triagePlace: AtlasPlaceView = {
      ...SAMPLE_PLACE,
      id: "44444444-4444-4444-4444-444444444444",
      canonicalName: "Kazimierz Cafe",
      visitStatus: "NEEDS_TRIAGE",
    };

    const onMarkVisited = vi.fn();
    const onMarkUnvisited = vi.fn();

    render(
      <PlaceSelectionDialog
        title="Selected area (3 places)"
        places={[SAMPLE_PLACE, visitedPlace, triagePlace]}
        isSubmitting={false}
        onClose={vi.fn()}
        onMarkVisited={onMarkVisited}
        onMarkUnvisited={onMarkUnvisited}
      />,
    );

    const visitBtn = screen.getByTestId("confirm-bulk-visit-button");
    const unvisitBtn = screen.getByTestId("confirm-bulk-unvisited-button");
    expect(visitBtn).toHaveTextContent("Mark 2 as visited");
    expect(unvisitBtn).toHaveTextContent("Mark 1 unvisited");

    fireEvent.click(visitBtn);
    expect(onMarkVisited).toHaveBeenCalledWith([SAMPLE_PLACE.id, triagePlace.id]);

    fireEvent.click(unvisitBtn);
    expect(onMarkUnvisited).toHaveBeenCalledWith([visitedPlace.id]);

    fireEvent.change(screen.getByPlaceholderText("Filter checklist..."), {
      target: { value: "Hala" },
    });
    expect(screen.getAllByRole("checkbox")).toHaveLength(1);
    fireEvent.click(screen.getByRole("button", { name: "Uncheck all" }));
    expect(unvisitBtn).toBeDisabled();
    expect(visitBtn).toBeEnabled();

    fireEvent.change(screen.getByPlaceholderText("Filter checklist..."), {
      target: { value: "" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Check all" }));
    fireEvent.click(screen.getByRole("button", { name: "Uncheck all" }));
    expect(visitBtn).toBeDisabled();
    expect(unvisitBtn).toBeDisabled();
  });

  it("displays the batch note when more than 500 places are selected", () => {
    const manyPlaces: AtlasPlaceView[] = Array.from({ length: 501 }, (_, index) => ({
      ...SAMPLE_PLACE,
      id: `00000000-0000-0000-0000-${String(index).padStart(12, "0")}`,
      canonicalName: `Place ${index}`,
    }));

    render(
      <PlaceSelectionDialog
        title="Large selection"
        places={manyPlaces}
        isSubmitting={false}
        onClose={vi.fn()}
        onMarkVisited={vi.fn()}
        onMarkUnvisited={vi.fn()}
      />,
    );

    expect(screen.getByTestId("bulk-visit-dialog")).toHaveTextContent("Sent in batches of 500");
  });
});
