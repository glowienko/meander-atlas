import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { BrandMarkButton } from "./BrandMarkButton";

describe("BrandMarkButton", () => {
  it("renders with reduced-motion safeguard and triggers reset view", () => {
    const onResetView = vi.fn();

    render(<BrandMarkButton onResetView={onResetView} />);

    const button = screen.getByTestId("brand-logo-button");
    expect(button).toHaveClass("motion-reduce:transform-none");
    expect(screen.getByAltText("MeanderAtlas")).toHaveAttribute("src", "/logo-mark.png");

    fireEvent.click(button);
    expect(onResetView).toHaveBeenCalledTimes(1);
  });
});
