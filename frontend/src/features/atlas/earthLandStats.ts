const PERCENT_SCALE = 100;
const DECIMAL_PLACES = 2;
const SMALLEST_VISIBLE_PERCENT = 0.01;

export function formatEarthLandPercent(ratio: number): string {
  const percent = ratio * PERCENT_SCALE;
  if (!Number.isFinite(percent) || percent <= 0) {
    return "0.00%";
  }
  if (percent < SMALLEST_VISIBLE_PERCENT) {
    return "<0.01%";
  }
  return `${percent.toFixed(DECIMAL_PLACES)}%`;
}
