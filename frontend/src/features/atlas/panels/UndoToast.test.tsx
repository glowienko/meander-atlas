import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { UndoToast } from "./UndoToast";

describe("UndoToast", () => {
  it("renders the message and invokes undo", () => {
    const onUndo = vi.fn();

    render(
      <UndoToast
        message="Marked 1 place as visited"
        canUndo={true}
        isRestoring={false}
        onUndo={onUndo}
        onDismiss={vi.fn()}
      />,
    );

    expect(screen.getByTestId("atlas-undo-toast")).toHaveTextContent("Marked 1 place as visited");
    fireEvent.click(screen.getByTestId("atlas-undo-button"));
    expect(onUndo).toHaveBeenCalledTimes(1);
  });
});
