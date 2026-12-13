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

const GLYPH_SPECS: Readonly<Record<string, string>> = {
  "pin-icon-restaurant":
    "S M 7.5 4.5 L 7.5 19.5 M 5.5 4.5 L 5.5 9.5 M 9.5 4.5 L 9.5 9.5 M 5.5 9.5 L 9.5 9.5 M 16.5 4.5 L 16.5 19.5 M 16.5 4.5 Q 19.5 7 16.5 12",
  "pin-icon-cafe-bar":
    "S M 5.5 9 L 15.5 9 L 14.5 16 Q 10.5 17.5 6.5 16 Z M 15.5 10 A 16.5 12 2.2 -PI/2 PI/2 M 5 19 L 17 19",
  "pin-icon-hotel":
    "S M 4 7 L 4 18 M 4 14.5 L 20 14.5 M 20 11.5 L 20 18 M 6.5 11.5 L 11 11.5 M 12 11.5 L 19 11.5",
  "pin-icon-museum":
    "S M 4 9 L 12 4.5 L 20 9 Z M 6.5 9.5 L 6.5 17.5 M 12 9.5 L 12 17.5 M 17.5 9.5 L 17.5 17.5 M 4 18.5 L 20 18.5",
  "pin-icon-landmark": "S M 12 4 L 14.5 8.5 L 15.5 18.5 L 8.5 18.5 L 9.5 8.5 Z M 6 19 L 18 19",
  "pin-icon-sacral":
    "S M 12 4 L 12 8.5 M 9.8 6.2 L 14.2 6.2 M 7.5 13 A 12 13 4.5 PI 0 L 16.5 18.5 L 7.5 18.5 Z",
  "pin-icon-mountain": "S M 3.5 18 L 9.5 7 L 14 14.5 L 16.5 10.5 L 20.5 18 Z",
  "pin-icon-water":
    "S M 4 10 Q 6.5 7.5 9 10 Q 11.5 12.5 14 10 Q 16.5 7.5 20 10 M 4 15 Q 6.5 12.5 9 15 Q 11.5 17.5 14 15 Q 16.5 12.5 20 15",
  "pin-icon-nature-park":
    "S M 12 4.5 L 17 11 L 14.5 11 L 18.5 16 L 5.5 16 L 9.5 11 L 7 11 Z M 12 16 L 12 19.5",
  "pin-icon-viewpoint": "S M 4 12 Q 12 5.5 20 12 Q 12 18.5 4 12|F A 12 12 2.5 0 2PI",
  "pin-icon-groceries":
    "S M 4 6 L 6.5 6 L 8.5 15 L 18 15 L 19.5 9 L 7.2 9|F A 9.5 18.2 1.4 0 2PI A 16.8 18.2 1.4 0 2PI",
  "pin-icon-pharmacy": "S M 12 5.5 L 12 18.5 M 5.5 12 L 18.5 12",
  "pin-icon-restroom":
    "F A 8.5 6.5 1.8 0 2PI A 15.5 6.5 1.8 0 2PI|S M 8.5 9.5 L 8.5 18.5 M 6.5 13.5 L 10.5 13.5 M 15.5 9.5 L 13.5 15 L 17.5 15 Z M 15.5 15 L 15.5 18.5",
  "pin-icon-transport":
    "S M 7 5 L 17 5 L 17 15.5 L 7 15.5 Z M 7 10.5 L 17 10.5 M 9 15.5 L 7 19 M 15 15.5 L 17 19",
  "pin-icon-parking": "S M 8 18.5 L 8 5.5 L 13.5 5.5 A 13.5 9.2 3.7 -PI/2 PI/2 L 8 12.9",
  "pin-icon-shopping": "S M 6 9 L 18 9 L 17 19 L 7 19 Z M 9 9 A 12 9 3 PI 0",
  "pin-icon-airport":
    "S M 12 4.5 L 12 19.5 M 4.5 13 L 12 9.5 L 19.5 13 M 9 18.5 L 12 16.5 L 15 18.5",
};

const ICON_CANVAS_SIZE = 24;
const ICON_PIXEL_RATIO = 2;

const GLYPH_PATTERN = /[MLQAZ][^MLQAZ]*/g;

const GLYPH_ANGLES: Readonly<Record<string, number>> = {
  "0": 0,
  PI: Math.PI,
  "2PI": Math.PI * 2,
  "PI/2": Math.PI / 2,
  "-PI/2": -Math.PI / 2,
};

const glyphAngle = (token: string): number => GLYPH_ANGLES[token] ?? Number(token);

function drawGlyphPath(ctx: CanvasRenderingContext2D, path: string): void {
  for (const chunk of path.match(GLYPH_PATTERN) ?? []) {
    const [a = "0", b = "0", c = "0", d = "0", e = "0"] = chunk.slice(1).trim().split(/\s+/);
    switch (chunk.charAt(0)) {
      case "M":
        ctx.moveTo(Number(a), Number(b));
        break;
      case "L":
        ctx.lineTo(Number(a), Number(b));
        break;
      case "Q":
        ctx.quadraticCurveTo(Number(a), Number(b), Number(c), Number(d));
        break;
      case "A":
        ctx.arc(Number(a), Number(b), Number(c), glyphAngle(d), glyphAngle(e));
        break;
      default:
        ctx.closePath();
    }
  }
}

function drawGlyph(ctx: CanvasRenderingContext2D, spec: string): void {
  ctx.strokeStyle = "#ffffff";
  ctx.fillStyle = "#ffffff";
  ctx.lineWidth = 2;
  ctx.lineCap = "round";
  ctx.lineJoin = "round";
  for (const op of spec.split("|")) {
    ctx.beginPath();
    drawGlyphPath(ctx, op.slice(1));
    if (op.startsWith("F")) {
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

function createIconImageData(spec: string): ImageData | null {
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
  drawGlyph(ctx, spec);
  return ctx.getImageData(0, 0, ICON_CANVAS_SIZE, ICON_CANVAS_SIZE);
}

export function registerCategoryPinIcon(map: MapLibreMap, id: string): void {
  const spec = GLYPH_SPECS[id];
  if (!spec || map.hasImage(id)) {
    return;
  }
  const imageData = createIconImageData(spec);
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
