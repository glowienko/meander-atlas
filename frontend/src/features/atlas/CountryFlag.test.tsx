import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { CountryFlag } from "./CountryFlag";
import { countryName, normalizeCountryCode } from "./countryFlags";

describe("CountryFlag", () => {
  it("normalizes a known ISO-2 code into an accessible bundled flag", () => {
    render(<CountryFlag code=" pl " />);

    const flag = screen.getByTestId("country-flag-PL");
    expect(flag).toHaveClass("fi", "fi-pl");
    expect(flag).toHaveAttribute("role", "img");
    expect(flag).toHaveAttribute("aria-label", "Flag of Poland");
    expect(flag).toHaveAttribute("title", "Poland");
  });

  it("renders the neutral placeholder for missing, malformed, and unknown codes", () => {
    for (const code of [null, undefined, "", "ZZ", "ATA", "-99"]) {
      const { unmount } = render(<CountryFlag code={code} />);
      const fallback = screen.getByTestId("country-flag-fallback");
      expect(fallback).toHaveClass("fi", "fi-xx");
      expect(fallback).toHaveAttribute("role", "img");
      expect(fallback).toHaveAttribute("aria-label", "Flag of Unknown country");
      unmount();
    }
  });

  it("hides decorative flags from assistive technology", () => {
    const { container } = render(<CountryFlag code="PL" decorative />);
    const flag = container.querySelector(".fi-pl");
    expect(flag).not.toBeNull();
    expect(flag).toHaveAttribute("aria-hidden", "true");
    expect(flag).not.toHaveAttribute("role");
    expect(flag).not.toHaveAttribute("data-testid");
  });

  it("exposes country metadata lookups with a deterministic fallback", () => {
    expect(normalizeCountryCode(" pl ")).toBe("PL");
    expect(normalizeCountryCode("ZZ")).toBeNull();
    expect(normalizeCountryCode(null)).toBeNull();
    expect(countryName("pl")).toBe("Poland");
    expect(countryName("ZZ")).toBeNull();
  });
});
