import type { PlaceCategory, VisitStatus } from "../../api/client";

export const PAPER = "#faf9f6";
export const INK = "#16181d";
export const ACCENT = "#1d5b4c";
export const MUST_SEE_RING = "#d4a017";
export const FAVORITE_RING = "#b84a62";
export const SLATE_TEAL = "#214C5A";

export const STATUS_COLORS: Readonly<Record<VisitStatus, string>> = {
  VISITED: "#1f6f54",
  UNVISITED: "#c96a38",
  NEEDS_TRIAGE: "#6d597a",
};

export const STATUS_TEXT_COLORS: Readonly<Record<VisitStatus, string>> = {
  ...STATUS_COLORS,
  UNVISITED: "#b55829",
};

export const LIST_COLORS: readonly string[] = [
  "#1d5b4c",
  "#8c3b5a",
  SLATE_TEAL,
  "#7a4b12",
  "#4a4e8c",
  "#5c6b1f",
  "#8a5a44",
  "#2f6b7e",
];

export const LIST_FALLBACK_COLOR = "#1d5b4c";

export const CATEGORY_COLORS: Readonly<Record<PlaceCategory, string>> = {
  RESTAURANT: "#a34a2a",
  CAFE_BAR: "#7a4b12",
  HOTEL: "#4a4e8c",
  MUSEUM: "#6d597a",
  LANDMARK: "#8c3b5a",
  SACRAL: "#5b4a8a",
  MOUNTAIN: "#5c6b1f",
  WATER: "#2f6b7e",
  NATURE_PARK: "#2f6b3a",
  VIEWPOINT: "#8a5a44",
  GROCERIES: "#7c6a1a",
  PHARMACY: "#8c3b3b",
  RESTROOM: "#4f6b6b",
  TRANSPORT: "#3f5b70",
  PARKING: "#55505f",
  SHOPPING: "#7a3f6b",
  UNCATEGORIZED: "#6b6b6b",
};

export function fallbackListColor(accountLabel: string, listName: string): string {
  const key = `${accountLabel}:${listName}`;
  let hash = 2166136261;
  for (const character of key) {
    hash ^= character.codePointAt(0) ?? 0;
    hash = Math.imul(hash, 16777619);
  }
  return LIST_COLORS[(hash >>> 0) % LIST_COLORS.length] ?? LIST_FALLBACK_COLOR;
}

export function resolveListColor(
  accountLabel: string,
  listName: string,
  colorHex?: string | null,
): string {
  return colorHex ?? fallbackListColor(accountLabel, listName);
}

export function withAlpha(hex: string, alpha: number): string {
  const rgb = Number.parseInt(hex.slice(1), 16);
  return `rgba(${rgb >> 16}, ${(rgb >> 8) & 255}, ${rgb & 255}, ${alpha})`;
}
