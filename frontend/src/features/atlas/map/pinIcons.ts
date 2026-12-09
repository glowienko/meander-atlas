import type { Map as MapLibreMap } from "maplibre-gl";
import type { PlaceCategory } from "../../../api/client";

export type IconPlaceCategory = Exclude<PlaceCategory, "UNCATEGORIZED">;

const AIRPORT_PIN_ICON_ID = "pin-icon-airport";

const AIRPORT_SUBCATEGORIES = new Set(["airport", "aerodrome", "terminal"]);

export const PIN_ICON_CATEGORY_LIST = [
  "RESTAURANT",
  "CAFE_BAR",
  "HOTEL",
  "MUSEUM",
  "LANDMARK",
  "SACRAL",
  "MOUNTAIN",
  "WATER",
  "NATURE_PARK",
  "VIEWPOINT",
  "GROCERIES",
  "PHARMACY",
  "RESTROOM",
  "TRANSPORT",
  "PARKING",
  "SHOPPING",
] as const satisfies readonly IconPlaceCategory[];

const categoryIconId = (category: IconPlaceCategory): string =>
  `pin-icon-${category.toLowerCase().replaceAll("_", "-")}`;

export const PIN_ICON_IDS: Readonly<Record<IconPlaceCategory, string>> = Object.fromEntries(
  PIN_ICON_CATEGORY_LIST.map((category) => [category, categoryIconId(category)]),
) as Readonly<Record<IconPlaceCategory, string>>;

interface GlyphArc {
  cx: number;
  cy: number;
  radius: number;
  start: number;
  end: number;
}

type GlyphStep =
  | { move: readonly [number, number] }
  | { line: readonly [number, number] }
  | { curve: { control: readonly [number, number]; to: readonly [number, number] } }
  | { arc: GlyphArc }
  | { close: true };

interface GlyphOp {
  steps: readonly GlyphStep[];
  fill?: boolean;
}

const GLYPH_SPECS: Readonly<Record<string, readonly GlyphOp[]>> = {
  "pin-icon-restaurant": [
    {
      steps: [
        { move: [7.5, 4.5] },
        { line: [7.5, 19.5] },
        { move: [5.5, 4.5] },
        { line: [5.5, 9.5] },
        { move: [9.5, 4.5] },
        { line: [9.5, 9.5] },
        { move: [5.5, 9.5] },
        { line: [9.5, 9.5] },
        { move: [16.5, 4.5] },
        { line: [16.5, 19.5] },
        { move: [16.5, 4.5] },
        { curve: { control: [19.5, 7], to: [16.5, 12] } },
      ],
    },
  ],
  "pin-icon-cafe-bar": [
    {
      steps: [
        { move: [5.5, 9] },
        { line: [15.5, 9] },
        { line: [14.5, 16] },
        { curve: { control: [10.5, 17.5], to: [6.5, 16] } },
        { close: true },
        { move: [15.5, 10] },
        { arc: { cx: 16.5, cy: 12, radius: 2.2, start: -Math.PI / 2, end: Math.PI / 2 } },
        { move: [5, 19] },
        { line: [17, 19] },
      ],
    },
  ],
  "pin-icon-hotel": [
    {
      steps: [
        { move: [4, 7] },
        { line: [4, 18] },
        { move: [4, 14.5] },
        { line: [20, 14.5] },
        { move: [20, 11.5] },
        { line: [20, 18] },
        { move: [6.5, 11.5] },
        { line: [11, 11.5] },
        { move: [12, 11.5] },
        { line: [19, 11.5] },
      ],
    },
  ],
  "pin-icon-museum": [
    {
      steps: [
        { move: [4, 9] },
        { line: [12, 4.5] },
        { line: [20, 9] },
        { close: true },
        { move: [6.5, 9.5] },
        { line: [6.5, 17.5] },
        { move: [12, 9.5] },
        { line: [12, 17.5] },
        { move: [17.5, 9.5] },
        { line: [17.5, 17.5] },
        { move: [4, 18.5] },
        { line: [20, 18.5] },
      ],
    },
  ],
  "pin-icon-landmark": [
    {
      steps: [
        { move: [12, 4] },
        { line: [14.5, 8.5] },
        { line: [15.5, 18.5] },
        { line: [8.5, 18.5] },
        { line: [9.5, 8.5] },
        { close: true },
        { move: [6, 19] },
        { line: [18, 19] },
      ],
    },
  ],
  "pin-icon-sacral": [
    {
      steps: [
        { move: [12, 4] },
        { line: [12, 8.5] },
        { move: [9.8, 6.2] },
        { line: [14.2, 6.2] },
        { move: [7.5, 13] },
        { arc: { cx: 12, cy: 13, radius: 4.5, start: Math.PI, end: 0 } },
        { line: [16.5, 18.5] },
        { line: [7.5, 18.5] },
        { close: true },
      ],
    },
  ],
  "pin-icon-mountain": [
    {
      steps: [
        { move: [3.5, 18] },
        { line: [9.5, 7] },
        { line: [14, 14.5] },
        { line: [16.5, 10.5] },
        { line: [20.5, 18] },
        { close: true },
      ],
    },
  ],
  "pin-icon-water": [
    {
      steps: [
        { move: [4, 10] },
        { curve: { control: [6.5, 7.5], to: [9, 10] } },
        { curve: { control: [11.5, 12.5], to: [14, 10] } },
        { curve: { control: [16.5, 7.5], to: [20, 10] } },
        { move: [4, 15] },
        { curve: { control: [6.5, 12.5], to: [9, 15] } },
        { curve: { control: [11.5, 17.5], to: [14, 15] } },
        { curve: { control: [16.5, 12.5], to: [20, 15] } },
      ],
    },
  ],
  "pin-icon-nature-park": [
    {
      steps: [
        { move: [12, 4.5] },
        { line: [17, 11] },
        { line: [14.5, 11] },
        { line: [18.5, 16] },
        { line: [5.5, 16] },
        { line: [9.5, 11] },
        { line: [7, 11] },
        { close: true },
        { move: [12, 16] },
        { line: [12, 19.5] },
      ],
    },
  ],
  "pin-icon-viewpoint": [
    {
      steps: [
        { move: [4, 12] },
        { curve: { control: [12, 5.5], to: [20, 12] } },
        { curve: { control: [12, 18.5], to: [4, 12] } },
      ],
    },
    {
      steps: [{ arc: { cx: 12, cy: 12, radius: 2.5, start: 0, end: Math.PI * 2 } }],
      fill: true,
    },
  ],
  "pin-icon-groceries": [
    {
      steps: [
        { move: [4, 6] },
        { line: [6.5, 6] },
        { line: [8.5, 15] },
        { line: [18, 15] },
        { line: [19.5, 9] },
        { line: [7.2, 9] },
      ],
    },
    {
      steps: [
        { arc: { cx: 9.5, cy: 18.2, radius: 1.4, start: 0, end: Math.PI * 2 } },
        { arc: { cx: 16.8, cy: 18.2, radius: 1.4, start: 0, end: Math.PI * 2 } },
      ],
      fill: true,
    },
  ],
  "pin-icon-pharmacy": [
    {
      steps: [{ move: [12, 5.5] }, { line: [12, 18.5] }, { move: [5.5, 12] }, { line: [18.5, 12] }],
    },
  ],
  "pin-icon-restroom": [
    {
      steps: [
        { arc: { cx: 8.5, cy: 6.5, radius: 1.8, start: 0, end: Math.PI * 2 } },
        { arc: { cx: 15.5, cy: 6.5, radius: 1.8, start: 0, end: Math.PI * 2 } },
      ],
      fill: true,
    },
    {
      steps: [
        { move: [8.5, 9.5] },
        { line: [8.5, 18.5] },
        { move: [6.5, 13.5] },
        { line: [10.5, 13.5] },
        { move: [15.5, 9.5] },
        { line: [13.5, 15] },
        { line: [17.5, 15] },
        { close: true },
        { move: [15.5, 15] },
        { line: [15.5, 18.5] },
      ],
    },
  ],
  "pin-icon-transport": [
    {
      steps: [
        { move: [7, 5] },
        { line: [17, 5] },
        { line: [17, 15.5] },
        { line: [7, 15.5] },
        { close: true },
        { move: [7, 10.5] },
        { line: [17, 10.5] },
        { move: [9, 15.5] },
        { line: [7, 19] },
        { move: [15, 15.5] },
        { line: [17, 19] },
      ],
    },
  ],
  "pin-icon-parking": [
    {
      steps: [
        { move: [8, 18.5] },
        { line: [8, 5.5] },
        { line: [13.5, 5.5] },
        { arc: { cx: 13.5, cy: 9.2, radius: 3.7, start: -Math.PI / 2, end: Math.PI / 2 } },
        { line: [8, 12.9] },
      ],
    },
  ],
  "pin-icon-shopping": [
    {
      steps: [
        { move: [6, 9] },
        { line: [18, 9] },
        { line: [17, 19] },
        { line: [7, 19] },
        { close: true },
        { move: [9, 9] },
        { arc: { cx: 12, cy: 9, radius: 3, start: Math.PI, end: 0 } },
      ],
    },
  ],
  "pin-icon-airport": [
    {
      steps: [
        { move: [12, 4.5] },
        { line: [12, 19.5] },
        { move: [4.5, 13] },
        { line: [12, 9.5] },
        { line: [19.5, 13] },
        { move: [9, 18.5] },
        { line: [12, 16.5] },
        { line: [15, 18.5] },
      ],
    },
  ],
};

const ICON_CANVAS_SIZE = 24;
const ICON_PIXEL_RATIO = 2;

function drawGlyphSteps(ctx: CanvasRenderingContext2D, steps: readonly GlyphStep[]): void {
  for (const step of steps) {
    if ("move" in step) {
      ctx.moveTo(step.move[0], step.move[1]);
    } else if ("line" in step) {
      ctx.lineTo(step.line[0], step.line[1]);
    } else if ("curve" in step) {
      ctx.quadraticCurveTo(
        step.curve.control[0],
        step.curve.control[1],
        step.curve.to[0],
        step.curve.to[1],
      );
    } else if ("arc" in step) {
      ctx.arc(step.arc.cx, step.arc.cy, step.arc.radius, step.arc.start, step.arc.end);
    } else {
      ctx.closePath();
    }
  }
}

function drawGlyph(ctx: CanvasRenderingContext2D, ops: readonly GlyphOp[]): void {
  ctx.strokeStyle = "#ffffff";
  ctx.fillStyle = "#ffffff";
  ctx.lineWidth = 2;
  ctx.lineCap = "round";
  ctx.lineJoin = "round";
  for (const op of ops) {
    ctx.beginPath();
    drawGlyphSteps(ctx, op.steps);
    if (op.fill) {
      ctx.fill();
    } else {
      ctx.stroke();
    }
  }
}

export function pinIconId(category: PlaceCategory, subcategory?: string | null): string {
  if (category === "UNCATEGORIZED") {
    return "";
  }
  if (
    category === "TRANSPORT" &&
    subcategory &&
    AIRPORT_SUBCATEGORIES.has(subcategory.toLowerCase())
  ) {
    return AIRPORT_PIN_ICON_ID;
  }
  return PIN_ICON_IDS[category];
}

function createIconImageData(ops: readonly GlyphOp[]): ImageData | null {
  if (typeof document === "undefined") {
    return null;
  }
  const canvas = document.createElement("canvas");
  canvas.width = ICON_CANVAS_SIZE;
  canvas.height = ICON_CANVAS_SIZE;
  const ctx = canvas.getContext("2d");
  if (!ctx) {
    return null;
  }
  drawGlyph(ctx, ops);
  return ctx.getImageData(0, 0, ICON_CANVAS_SIZE, ICON_CANVAS_SIZE);
}

export function registerCategoryPinIcon(map: MapLibreMap, id: string): void {
  const ops = GLYPH_SPECS[id];
  if (!ops || map.hasImage(id)) {
    return;
  }
  const imageData = createIconImageData(ops);
  if (!imageData) {
    return;
  }
  map.addImage(
    id,
    {
      width: ICON_CANVAS_SIZE,
      height: ICON_CANVAS_SIZE,
      data: imageData.data,
    },
    { pixelRatio: ICON_PIXEL_RATIO },
  );
}

export function registerCategoryPinIcons(map: MapLibreMap): void {
  for (const id of Object.keys(GLYPH_SPECS)) {
    registerCategoryPinIcon(map, id);
  }
}
