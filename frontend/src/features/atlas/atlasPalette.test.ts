import { describe, expect, it } from "vitest";
import {
  fallbackListColor,
  LIST_COLORS,
  LIST_FALLBACK_COLOR,
  PAPER,
  resolveListColor,
  SLATE_TEAL,
} from "./atlasPalette";

const MINIMUM_PAPER_CONTRAST = 3;

function relativeLuminance(hex: string): number {
  const channels = [1, 3, 5].map((offset) => {
    const value = Number.parseInt(hex.slice(offset, offset + 2), 16) / 255;
    return value <= 0.03928 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
  });
  const [red = 0, green = 0, blue = 0] = channels;
  return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
}

function contrastOnPaper(hex: string): number {
  const paper = relativeLuminance(PAPER);
  const color = relativeLuminance(hex);
  const [lighter, darker] = paper > color ? [paper, color] : [color, paper];
  return (lighter + 0.05) / (darker + 0.05);
}

describe("atlas list palette", () => {
  it("keeps the brand slate-teal as the cluster color", () => {
    expect(SLATE_TEAL).toBe("#214C5A");
  });

  it("offers twelve unique vivid list colors", () => {
    expect(LIST_COLORS).toHaveLength(12);
    expect(new Set(LIST_COLORS).size).toBe(LIST_COLORS.length);
    for (const hex of LIST_COLORS) {
      expect(hex).toMatch(/^#[0-9A-F]{6}$/);
    }
  });

  it("keeps every list color readable on warm paper", () => {
    for (const hex of LIST_COLORS) {
      expect(contrastOnPaper(hex), `contrast of ${hex}`).toBeGreaterThanOrEqual(
        MINIMUM_PAPER_CONTRAST,
      );
    }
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
