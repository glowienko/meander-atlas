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

  it("assigns a stable fallback color per list name across reloads", () => {
    const first = fallbackListColor("Starred");
    expect(fallbackListColor("Starred")).toBe(first);
    expect(LIST_COLORS).toContain(first);
    expect(fallbackListColor("Ulubione")).toBe(fallbackListColor("Ulubione"));
    expect(LIST_FALLBACK_COLOR).toBe(LIST_COLORS[0]);
  });

  it("prefers a stored preference color over the palette fallback", () => {
    expect(resolveListColor("Starred", "#8c3b5a")).toBe("#8c3b5a");
    expect(resolveListColor("Starred", null)).toBe(fallbackListColor("Starred"));
    expect(resolveListColor("Starred", undefined)).toBe(fallbackListColor("Starred"));
  });
});
