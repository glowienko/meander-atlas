import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { AtlasPlaceView } from "../../../api/client";
import { SAMPLE_PLACE } from "../../../test/atlasFixtures";
import { formatVisitDates, PlaceDetailCard } from "./PlaceDetailCard";

function detailCardElement(
  place: AtlasPlaceView,
  overrides: Partial<Parameters<typeof PlaceDetailCard>[0]> = {},
  keyName?: string,
) {
  return (
    <PlaceDetailCard
      key={keyName}
      place={place}
      lists={[]}
      isMutating={false}
      onClose={vi.fn()}
      onUpdateVisitStatus={vi.fn()}
      onUpdateCategory={vi.fn()}
      onUpdateNote={vi.fn()}
      onUpdateLists={vi.fn()}
      {...overrides}
    />
  );
}

describe("PlaceDetailCard", () => {
  it("sanitizes external URLs and triggers status, category, note, list, and delete updates", () => {
    const onUpdateVisitStatus = vi.fn();
    const onUpdateCategory = vi.fn();
    const onUpdateNote = vi.fn();
    const onUpdateLists = vi.fn();
    const onDeletePlace = vi.fn();
    const listFacets = [
      {
        listName: "Starred",
        listKind: "STARRED" as const,
        placeCount: 1,
        hidden: false,
      },
      {
        listName: "Food",
        listKind: "CUSTOM" as const,
        placeCount: 2,
        hidden: false,
      },
    ];
    const { rerender } = render(
      <PlaceDetailCard
        place={SAMPLE_PLACE}
        lists={listFacets}
        isMutating={false}
        onClose={vi.fn()}
        onUpdateVisitStatus={onUpdateVisitStatus}
        onUpdateCategory={onUpdateCategory}
        onUpdateNote={onUpdateNote}
        onUpdateLists={onUpdateLists}
        onDeletePlace={onDeletePlace}
      />,
    );

    const card = screen.getByTestId("place-detail-card");
    expect(card).toHaveTextContent("Wawel Royal Castle");
    expect(card).toHaveTextContent("Bucket list");
    expect(card).toHaveTextContent("castle");
    const categorySelect = screen.getByTestId("place-category-select");
    expect(categorySelect).toHaveValue("LANDMARK");
    fireEvent.change(categorySelect, { target: { value: "GROCERIES" } });
    expect(onUpdateCategory).toHaveBeenCalledWith(SAMPLE_PLACE, "GROCERIES");

    fireEvent.change(screen.getByTestId("place-note-input"), {
      target: { value: "  Return for the courtyard at dusk.  " },
    });
    fireEvent.click(screen.getByTestId("place-note-save-button"));
    expect(onUpdateNote).toHaveBeenCalledWith(
      SAMPLE_PLACE,
      "  Return for the courtyard at dusk.  ",
    );

    fireEvent.change(screen.getByTestId("place-list-new-name"), {
      target: { value: "Weekend Krakow" },
    });
    fireEvent.click(screen.getByTestId("place-list-add-button"));
    expect(onUpdateLists).toHaveBeenCalledWith(SAMPLE_PLACE, [
      { listName: "Starred", listKind: "STARRED" },
      { listName: "Weekend Krakow", listKind: "CUSTOM" },
    ]);

    fireEvent.click(screen.getByTestId("remove-place-list-button"));
    expect(onUpdateLists).toHaveBeenCalledWith(SAMPLE_PLACE, []);

    const link = screen.getByRole("link", { name: /Google Maps/i });
    expect(link).toHaveAttribute("href", "https://maps.google.com/?cid=123");

    fireEvent.click(screen.getByTestId("place-delete-button"));
    expect(screen.getByTestId("place-delete-confirm-bar")).toBeVisible();
    fireEvent.click(screen.getByTestId("place-delete-confirm"));
    expect(onDeletePlace).toHaveBeenCalledWith(SAMPLE_PLACE);

    fireEvent.click(screen.getByRole("button", { name: "Mark Visited" }));
    expect(onUpdateVisitStatus).toHaveBeenCalledWith(SAMPLE_PLACE, "VISITED");

    const unsafePlace: AtlasPlaceView = {
      ...SAMPLE_PLACE,
      visitStatus: "VISITED",
      visitSource: "TIMELINE",
      visitCount: 2,
      category: "GROCERIES",
      categorySource: "MANUAL",
      memberships: [
        {
          listName: "Starred",
          listKind: "STARRED",
          sourceUrl: "javascript:alert(1)",
        },
      ],
    };
    rerender(
      <PlaceDetailCard
        place={unsafePlace}
        lists={listFacets}
        isMutating={false}
        onClose={vi.fn()}
        onUpdateVisitStatus={onUpdateVisitStatus}
        onUpdateCategory={onUpdateCategory}
        onUpdateNote={onUpdateNote}
        onUpdateLists={onUpdateLists}
        onDeletePlace={onDeletePlace}
      />,
    );

    expect(screen.queryByRole("link", { name: /Google Maps/i })).not.toBeInTheDocument();
    expect(screen.getByTestId("place-detail-card")).toHaveTextContent("2 visits");
    expect(screen.getByTestId("place-visit-status")).toHaveTextContent("Visited · Timeline");
    expect(screen.getByTestId("place-category-manual-badge")).toHaveTextContent("Manual");
  });

  it("renders the Google review as a quote block instead of a membership chip", () => {
    const reviewedPlace: AtlasPlaceView = {
      ...SAMPLE_PLACE,
      memberships: [
        ...SAMPLE_PLACE.memberships,
        {
          listName: "Moje opinie z Google Maps",
          listKind: "REVIEW",
          note: "The courtyard at dusk is unforgettable.",
        },
      ],
    };

    render(detailCardElement(reviewedPlace));

    const reviewBlock = screen.getByTestId("place-review-block");
    expect(reviewBlock).toHaveAttribute("aria-label", "Moje opinie z Google Maps o tym miejscu");
    expect(reviewBlock).toHaveTextContent("Moje opinie z Google Maps o tym miejscu");
    expect(within(reviewBlock).getByTestId("place-review-quote")).toHaveTextContent(
      "The courtyard at dusk is unforgettable.",
    );
    expect(
      screen.queryByRole("button", { name: "Remove from Moje opinie z Google Maps" }),
    ).toBeNull();
    expect(screen.getByRole("button", { name: "Remove from Starred" })).toBeInTheDocument();
  });

  it("formats and renders visit dates", () => {
    expect(formatVisitDates(undefined, undefined)).toBeNull();
    expect(formatVisitDates("not-a-date", "")).toBeNull();
    expect(formatVisitDates("2025-10-12T10:00:00Z", undefined)).toBe("Visited Oct 2025");
    expect(formatVisitDates("2025-10-01T00:00:00Z", "2025-10-20T00:00:00Z")).toBe(
      "Visited Oct 2025",
    );
    expect(formatVisitDates("2024-10-05T00:00:00Z", "2026-03-14T00:00:00Z")).toBe(
      "First Oct 2024 · Last Mar 2026",
    );

    const visitedPlace: AtlasPlaceView = {
      ...SAMPLE_PLACE,
      visitStatus: "VISITED",
      visitCount: 2,
      firstVisitedAt: "2024-10-05T00:00:00Z",
      lastVisitedAt: "2026-03-14T00:00:00Z",
    };

    const onUpdateNote = vi.fn();
    const { rerender } = render(detailCardElement(visitedPlace, { onUpdateNote }));
    expect(screen.getByTestId("place-visit-dates")).toHaveTextContent(
      "First Oct 2024 · Last Mar 2026",
    );

    fireEvent.change(screen.getByTestId("place-note-input"), {
      target: { value: "Sunday morning light" },
    });
    fireEvent.click(screen.getByTestId("place-note-save-button"));
    expect(onUpdateNote).toHaveBeenCalledWith(visitedPlace, "Sunday morning light");

    rerender(detailCardElement(SAMPLE_PLACE));
    expect(screen.queryByTestId("place-visit-dates")).not.toBeInTheDocument();
  });

  it("resets the inline note draft when the keyed place changes and echoes the saved value", () => {
    const { rerender } = render(detailCardElement(SAMPLE_PLACE, {}, "note-draft-before"));

    fireEvent.change(screen.getByTestId("place-note-input"), {
      target: { value: "  Untrimmed draft  " },
    });

    const savedPlace: AtlasPlaceView = {
      ...SAMPLE_PLACE,
      personalNote: "Untrimmed draft",
    };
    rerender(detailCardElement(savedPlace, {}, "note-draft-after"));

    expect(screen.getByTestId("place-note-input")).toHaveValue("Untrimmed draft");
  });

  it("renders the photo banner, attribution, fallback, and approximate location badge", () => {
    const approxWithPhoto: AtlasPlaceView = {
      ...SAMPLE_PLACE,
      coordSource: "TAKEOUT_S2_APPROX",
      photoUrl: "https://upload.wikimedia.org/wikipedia/commons/thumb/wawel.jpg",
    };

    const { rerender } = render(detailCardElement(approxWithPhoto));

    const banner = screen.getByTestId("place-photo-banner");
    expect(banner).toHaveTextContent("Wikimedia");
    const img = screen.getByRole("img", { name: "Wawel Royal Castle" });
    expect(img).toHaveAttribute(
      "src",
      "https://upload.wikimedia.org/wikipedia/commons/thumb/wawel.jpg",
    );
    expect(screen.getByTestId("place-approx-location-badge")).toHaveTextContent(
      "Approximate location",
    );

    fireEvent.error(img);
    expect(screen.queryByTestId("place-photo-banner")).not.toBeInTheDocument();

    const upgradedOpenCatalog: AtlasPlaceView = {
      ...SAMPLE_PLACE,
      coordSource: "OPEN_CATALOG",
      photoUrl: "javascript:alert(1)",
    };
    rerender(detailCardElement(upgradedOpenCatalog));

    expect(screen.queryByTestId("place-approx-location-badge")).not.toBeInTheDocument();
    expect(screen.queryByTestId("place-photo-banner")).not.toBeInTheDocument();
  });
});
