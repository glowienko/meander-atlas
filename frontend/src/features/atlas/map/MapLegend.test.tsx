import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { MapLegend } from "./MapLegend";

describe("MapLegend", () => {
  it("toggles the popover and shifts left when the dossier is open", () => {
    const { container, rerender } = render(
      <MapLegend dossierOpen={false} colorBy="status" lists={[]} />,
    );

    expect(screen.queryByTestId("map-legend-popover")).not.toBeInTheDocument();
    const toggle = screen.getByTestId("map-legend-toggle");
    expect(toggle).toHaveAttribute("aria-expanded", "false");
    expect(container.firstElementChild).toHaveClass("right-4");
    expect(container.firstElementChild).not.toHaveClass("md:right-(--atlas-dossier-offset)");

    fireEvent.click(toggle);
    expect(toggle).toHaveAttribute("aria-expanded", "true");
    const popover = screen.getByTestId("map-legend-popover");
    expect(popover).toHaveTextContent("Visited (darker = higher %)");
    expect(popover).toHaveTextContent("Must-See / Preferred Hotel");

    rerender(<MapLegend dossierOpen={true} colorBy="status" lists={[]} />);
    expect(container.firstElementChild).toHaveClass("md:right-(--atlas-dossier-offset)");

    fireEvent.click(screen.getByRole("button", { name: "Close map legend" }));
    expect(screen.queryByTestId("map-legend-popover")).not.toBeInTheDocument();
  });
});
