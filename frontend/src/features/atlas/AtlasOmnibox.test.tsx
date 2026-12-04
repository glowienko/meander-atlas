import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { SearchResultView } from "../../api/client";
import * as client from "../../api/client";
import { AtlasOmnibox } from "./AtlasOmnibox";
import { omniboxResultGroups } from "./useAtlasQueries";

const CITY_RESULT: SearchResultView = {
  kind: "CITY",
  id: "3094802",
  label: "Kraków",
  sublabel: "PL",
  lat: 50.0614,
  lng: 19.9366,
  zoom: 10,
  bbox: undefined,
  score: 1,
};

const PLACE_RESULT: SearchResultView = {
  kind: "PLACE",
  id: "11111111-1111-1111-1111-111111111111",
  label: "Paris Boutique",
  sublabel: "Krakow",
  lat: 50.054,
  lng: 19.9354,
  zoom: 14,
  bbox: undefined,
  score: 1,
};

const COUNTRY_RESULT: SearchResultView = {
  kind: "COUNTRY",
  id: "PL",
  label: "Poland",
  sublabel: "PL",
  lat: 52,
  lng: 19,
  zoom: undefined,
  bbox: { minLng: 14, minLat: 49, maxLng: 24.2, maxLat: 55 },
  score: 1,
};

const ADMIN1_RESULT: SearchResultView = {
  kind: "ADMIN1",
  id: "PL-12",
  label: "Małopolskie",
  sublabel: "Poland",
  lat: 50,
  lng: 20,
  zoom: undefined,
  bbox: { minLng: 19, minLat: 49.4, maxLng: 21.2, maxLat: 50.6 },
  score: 1,
};

const wait = (ms: number) =>
  new Promise((resolve) => {
    setTimeout(resolve, ms);
  });

function searchResponse(results: SearchResultView[]) {
  return { results };
}

function renderOmnibox(onSelectResult: (result: SearchResultView) => void = vi.fn()) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  const view = render(
    <QueryClientProvider client={queryClient}>
      <AtlasOmnibox onSelectResult={onSelectResult} />
    </QueryClientProvider>,
  );
  return { ...view, onSelectResult };
}

async function typeQuery(text: string) {
  await fireEvent.change(screen.getByTestId("omnibox-input"), { target: { value: text } });
}

describe("AtlasOmnibox", () => {
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it("debounces search requests by 200ms and skips queries shorter than two chars", async () => {
    const fetchSpy = vi.spyOn(client, "fetchUnifiedSearch");
    renderOmnibox();

    await typeQuery("K");
    await wait(400);
    expect(fetchSpy).not.toHaveBeenCalled();
    expect(screen.queryByTestId("omnibox-results")).not.toBeInTheDocument();

    await typeQuery("Krak");
    await wait(150);
    expect(fetchSpy).not.toHaveBeenCalled();
    await waitFor(() => {
      expect(fetchSpy).toHaveBeenCalledTimes(1);
    });
    expect(fetchSpy).toHaveBeenCalledWith("Krak");
  });

  it("renders grouped results with loading, match, and empty states", async () => {
    let resolveSearch: (response: { results: SearchResultView[] }) => void = () => {};
    const fetchSpy = vi.spyOn(client, "fetchUnifiedSearch").mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveSearch = resolve;
        }),
    );
    renderOmnibox();

    await typeQuery("Krak");
    await waitFor(() => {
      expect(screen.getByRole("status")).toHaveTextContent("Searching…");
    });
    await waitFor(() => {
      expect(fetchSpy).toHaveBeenCalledWith("Krak");
    });

    resolveSearch(searchResponse([PLACE_RESULT, CITY_RESULT]));
    await waitFor(() => {
      expect(screen.getByTestId("omnibox-option-0")).toBeInTheDocument();
    });
    expect(screen.getByText("Saved places")).toBeInTheDocument();
    expect(screen.getByText("Cities")).toBeInTheDocument();
    expect(screen.getByTestId("omnibox-option-0")).toHaveTextContent("Paris Boutique");
    expect(screen.getByTestId("omnibox-option-0")).toHaveAttribute("aria-selected", "true");
    expect(screen.getByTestId("omnibox-option-1")).toHaveTextContent("Kraków");

    fetchSpy.mockResolvedValue(searchResponse([]));
    await typeQuery("zzzz");
    await waitFor(() => {
      expect(screen.getByRole("status")).toHaveTextContent("No matches for “zzzz”");
    });
  });

  it("moves the active option with arrow keys and selects it with Enter", async () => {
    vi.spyOn(client, "fetchUnifiedSearch").mockResolvedValue(
      searchResponse([PLACE_RESULT, CITY_RESULT, ADMIN1_RESULT, COUNTRY_RESULT]),
    );
    const { onSelectResult } = renderOmnibox();
    const input = screen.getByTestId("omnibox-input");

    await typeQuery("Krak");
    await waitFor(() => {
      expect(screen.getByTestId("omnibox-option-0")).toBeInTheDocument();
    });
    expect(input).toHaveAttribute("aria-activedescendant", "omnibox-option-0");

    await fireEvent.keyDown(input, { key: "ArrowDown" });
    expect(input).toHaveAttribute("aria-activedescendant", "omnibox-option-1");

    await fireEvent.keyDown(input, { key: "ArrowUp" });
    expect(input).toHaveAttribute("aria-activedescendant", "omnibox-option-0");

    await fireEvent.keyDown(input, { key: "ArrowDown" });
    await fireEvent.keyDown(input, { key: "ArrowDown" });
    await fireEvent.keyDown(input, { key: "ArrowDown" });
    expect(input).toHaveAttribute("aria-activedescendant", "omnibox-option-3");

    await fireEvent.keyDown(input, { key: "ArrowDown" });
    expect(input).toHaveAttribute("aria-activedescendant", "omnibox-option-3");

    await fireEvent.keyDown(input, { key: "Enter" });
    expect(onSelectResult).toHaveBeenCalledWith(COUNTRY_RESULT);
    expect(screen.queryByTestId("omnibox-results")).not.toBeInTheDocument();
    expect(screen.getByTestId("omnibox-input")).toHaveValue("");
  });

  it("closes the popup on Escape and reopens when typing again", async () => {
    vi.spyOn(client, "fetchUnifiedSearch").mockResolvedValue(searchResponse([CITY_RESULT]));
    renderOmnibox();

    await typeQuery("Krak");
    await waitFor(() => {
      expect(screen.getByTestId("omnibox-option-0")).toBeInTheDocument();
    });

    await fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByTestId("omnibox-results")).not.toBeInTheDocument();

    await typeQuery("Krakó");
    await waitFor(() => {
      expect(screen.getByTestId("omnibox-option-0")).toBeInTheDocument();
    });
  });

  it("selects clicked options", async () => {
    vi.spyOn(client, "fetchUnifiedSearch").mockResolvedValue(
      searchResponse([PLACE_RESULT, CITY_RESULT]),
    );
    const { onSelectResult } = renderOmnibox();

    await typeQuery("Krak");
    await waitFor(() => {
      expect(screen.getByTestId("omnibox-option-1")).toBeInTheDocument();
    });

    await fireEvent.click(screen.getByTestId("omnibox-option-1"));
    expect(onSelectResult).toHaveBeenCalledWith(CITY_RESULT);
  });

  it("reopens hints on focus after Escape, clears with the clear button, and focuses on slash", async () => {
    vi.spyOn(client, "fetchUnifiedSearch").mockResolvedValue(searchResponse([CITY_RESULT]));
    renderOmnibox();
    const input = screen.getByTestId("omnibox-input");

    await fireEvent.keyDown(window, { key: "/" });
    expect(document.activeElement).toBe(input);

    await typeQuery("Krak");
    await waitFor(() => {
      expect(screen.getByTestId("omnibox-option-0")).toBeInTheDocument();
    });

    await fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByTestId("omnibox-results")).not.toBeInTheDocument();

    await fireEvent.click(input);
    expect(screen.getByTestId("omnibox-option-0")).toBeInTheDocument();

    await fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByTestId("omnibox-results")).not.toBeInTheDocument();

    await fireEvent.focus(input);
    expect(screen.getByTestId("omnibox-option-0")).toBeInTheDocument();

    await fireEvent.click(screen.getByTestId("omnibox-clear"));
    expect(input).toHaveValue("");
    expect(screen.queryByTestId("omnibox-results")).not.toBeInTheDocument();
  });

  it("shows an error state when search fails and ignores Enter while debouncing", async () => {
    vi.spyOn(client, "fetchUnifiedSearch").mockRejectedValueOnce(new Error("Offline"));
    const { onSelectResult } = renderOmnibox();
    const input = screen.getByTestId("omnibox-input");

    await typeQuery("Krak");
    await fireEvent.keyDown(input, { key: "Enter" });
    expect(onSelectResult).not.toHaveBeenCalled();

    await waitFor(() => {
      expect(screen.getByRole("status")).toHaveTextContent("Could not search right now.");
    });
  });

  it("caps groups at four entries when multiple groups exist and expands on demand", async () => {
    const manyPlaces = Array.from({ length: 6 }, (_, index) => ({
      ...PLACE_RESULT,
      id: `00000000-0000-0000-0000-00000000000${index}`,
      label: `Paris Spot ${index}`,
    }));
    vi.spyOn(client, "fetchUnifiedSearch").mockResolvedValue(
      searchResponse([...manyPlaces, CITY_RESULT, COUNTRY_RESULT]),
    );
    renderOmnibox();

    await typeQuery("Paris");
    await waitFor(() => {
      expect(screen.getByTestId("omnibox-expand-PLACE")).toBeInTheDocument();
    });
    expect(screen.getByText("Kraków")).toBeInTheDocument();
    expect(screen.getByText("Poland")).toBeInTheDocument();
    expect(screen.queryByText("Paris Spot 4")).not.toBeInTheDocument();

    await fireEvent.click(screen.getByTestId("omnibox-expand-PLACE"));
    expect(screen.getByText("Paris Spot 4")).toBeInTheDocument();
    expect(screen.getByText("Paris Spot 5")).toBeInTheDocument();
  });
});

describe("omniboxResultGroups", () => {
  it("groups results by kind preserving result order within each group", () => {
    const groups = omniboxResultGroups([PLACE_RESULT, CITY_RESULT, ADMIN1_RESULT, COUNTRY_RESULT]);

    expect(groups.map((group) => group.kind)).toEqual(["PLACE", "CITY", "ADMIN1", "COUNTRY"]);
    expect(groups[0]?.entries).toEqual([PLACE_RESULT]);
    expect(groups[1]?.entries).toEqual([CITY_RESULT]);
  });

  it("returns an empty list for empty results", () => {
    expect(omniboxResultGroups([])).toEqual([]);
  });
});
