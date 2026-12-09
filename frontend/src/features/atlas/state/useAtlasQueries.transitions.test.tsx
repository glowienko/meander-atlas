import { describe, expect, it } from "vitest";
import { SAMPLE_PLACE, SECOND_PLACE } from "../../../test/atlasFixtures";
import {
  withCategoryState,
  withListsState,
  withNoteState,
  withVisitState,
} from "./useAtlasQueries";

describe("atlas place state transitions", () => {
  it("applies a visit result to the matching selected place only", () => {
    const result = {
      placeId: SAMPLE_PLACE.id,
      status: "VISITED" as const,
      source: "MANUAL_SINGLE" as const,
      visitCount: 1,
      firstVisitedAt: "2026-11-27T10:00:00Z",
      lastVisitedAt: "2026-11-27T10:00:00Z",
      previousState: { placeId: SAMPLE_PLACE.id, status: "UNVISITED" as const, visitCount: 0 },
    };

    expect(withVisitState(SAMPLE_PLACE, result)).toMatchObject({
      id: SAMPLE_PLACE.id,
      visitStatus: "VISITED",
      visitCount: 1,
      lastVisitedAt: "2026-11-27T10:00:00Z",
    });
    expect(withVisitState(SECOND_PLACE, result)).toBe(SECOND_PLACE);
  });

  it("applies a category result to the matching selected place only", () => {
    const result = {
      placeId: SAMPLE_PLACE.id,
      category: "GROCERIES" as const,
      subcategory: "supermarket",
      categorySource: "MANUAL" as const,
    };

    expect(withCategoryState(SAMPLE_PLACE, result)).toMatchObject({
      id: SAMPLE_PLACE.id,
      category: "GROCERIES",
      subcategory: "supermarket",
      categorySource: "MANUAL",
    });
    expect(withCategoryState(SECOND_PLACE, result)).toBe(SECOND_PLACE);
  });

  it("applies a personal note result to the matching selected place only", () => {
    const result = { placeId: SAMPLE_PLACE.id, personalNote: "Courtyard at dusk" };

    expect(withNoteState(SAMPLE_PLACE, result)).toMatchObject({
      id: SAMPLE_PLACE.id,
      personalNote: "Courtyard at dusk",
    });
    expect(withNoteState(SECOND_PLACE, result)).toBe(SECOND_PLACE);
  });

  it("applies a lists result to the matching selected place only", () => {
    const result = {
      placeId: SAMPLE_PLACE.id,
      derivedRole: "FAVORITE" as const,
      memberships: [{ listName: "Summer", listKind: "FAVORITE" as const }],
    };

    expect(withListsState(SAMPLE_PLACE, result)).toMatchObject({
      id: SAMPLE_PLACE.id,
      derivedRole: "FAVORITE",
      memberships: result.memberships,
    });
    expect(withListsState(SECOND_PLACE, result)).toBe(SECOND_PLACE);
  });
});
