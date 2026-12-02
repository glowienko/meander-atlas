import { describe, expect, it } from "vitest";
import {
  fallbackListColor,
  LIST_COLORS,
  LIST_FALLBACK_COLOR,
  resolveListColor,
  SLATE_TEAL,
} from "./atlasPalette";

describe("atlas list palette", () => {
  it("pins the brand slate-teal and a unique accessible palette", () => {
    expect(SLATE_TEAL).toBe("#214C5A");
    expect(LIST_COLORS).toContain(SLATE_TEAL);
    expect(new Set(LIST_COLORS).size).toBe(LIST_COLORS.length);
    expect(LIST_COLORS.length).toBeGreaterThanOrEqual(8);
  });

  it("assigns a stable fallback color per account and list across reloads", () => {
    const first = fallbackListColor("personal", "Starred");
    expect(fallbackListColor("personal", "Starred")).toBe(first);
    expect(LIST_COLORS).toContain(first);
    expect(fallbackListColor("secondary", "Starred")).toBe(
      fallbackListColor("secondary", "Starred"),
    );
    expect(LIST_FALLBACK_COLOR).toBe(LIST_COLORS[0]);
  });

  it("prefers a stored preference color over the palette fallback", () => {
    expect(resolveListColor("personal", "Starred", "#8c3b5a")).toBe("#8c3b5a");
    expect(resolveListColor("personal", "Starred", null)).toBe(
      fallbackListColor("personal", "Starred"),
    );
    expect(resolveListColor("personal", "Starred", undefined)).toBe(
      fallbackListColor("personal", "Starred"),
    );
  });
});
