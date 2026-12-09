import { describe, expect, it } from "vitest";
import { formatEarthLandPercent } from "./TravelStatsPanel";

describe("formatEarthLandPercent", () => {
  it("rounds to two decimals with a stable percent suffix", () => {
    expect(formatEarthLandPercent(0.008244106)).toBe("0.82%");
    expect(formatEarthLandPercent(0.0042)).toBe("0.42%");
    expect(formatEarthLandPercent(1)).toBe("100.00%");
  });

  it("keeps tiny non-zero coverage honest and zero exact", () => {
    expect(formatEarthLandPercent(0)).toBe("0.00%");
    expect(formatEarthLandPercent(0.000049)).toBe("<0.01%");
    expect(formatEarthLandPercent(Number.NaN)).toBe("0.00%");
    expect(formatEarthLandPercent(Number.POSITIVE_INFINITY)).toBe("0.00%");
  });
});
