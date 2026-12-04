import { Building2, Globe2, MapPin, Search } from "lucide-react";
import { type KeyboardEvent, useEffect, useRef, useState } from "react";
import type { SearchKind, SearchResultView } from "../../api/client";
import { MIN_OMNIBOX_QUERY_LENGTH, omniboxResultGroups, useUnifiedSearch } from "./useAtlasQueries";
import { usePopoverDismiss } from "./usePopoverDismiss";

const OMNIBOX_DEBOUNCE_MS = 200;
const OMNIBOX_RESULTS_ID = "omnibox-results";

const KIND_HEADINGS: Readonly<Record<SearchKind, string>> = {
  PLACE: "Places",
  CITY: "Cities",
  ADMIN1: "Regions",
  COUNTRY: "Countries",
};

const KIND_ICONS: Readonly<Record<SearchKind, typeof MapPin>> = {
  PLACE: MapPin,
  CITY: Building2,
  ADMIN1: Globe2,
  COUNTRY: Globe2,
};

function useDebouncedValue<T>(value: T, delayMs: number): T {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(value), delayMs);
    return () => window.clearTimeout(timer);
  }, [value, delayMs]);
  return debounced;
}

interface OmniboxListboxProps {
  isLoading: boolean;
  query: string;
  results: readonly SearchResultView[];
  activeIndex: number;
  onActiveIndexChange: (index: number) => void;
  onSelect: (result: SearchResultView) => void;
}

function OmniboxListbox({
  isLoading,
  query,
  results,
  activeIndex,
  onActiveIndexChange,
  onSelect,
}: OmniboxListboxProps) {
  return (
    <div
      id={OMNIBOX_RESULTS_ID}
      role="listbox"
      data-testid="omnibox-results"
      aria-label="Search results"
      className="absolute top-10 left-0 z-30 max-h-96 w-full overflow-y-auto rounded-2xl border border-atlas-border bg-atlas-surface p-2 text-left text-[13px] shadow-lg backdrop-blur-md"
    >
      {isLoading && results.length === 0 ? (
        <p className="px-2 py-2 text-atlas-muted" role="status">
          Searching…
        </p>
      ) : results.length === 0 ? (
        <p className="px-2 py-2 text-atlas-muted" role="status">
          No matches for “{query.trim()}”
        </p>
      ) : (
        omniboxResultGroups(results).map((group) => (
          <div key={group.kind}>
            <p className="px-2 pt-1.5 pb-1 text-[11px] font-semibold tracking-wide text-atlas-muted uppercase">
              {KIND_HEADINGS[group.kind]}
            </p>
            {group.entries.map((entry) => {
              const flatIndex = results.indexOf(entry);
              const KindIcon = KIND_ICONS[entry.kind];
              return (
                <button
                  key={`${entry.kind}:${entry.id}`}
                  type="button"
                  id={`omnibox-option-${flatIndex}`}
                  role="option"
                  data-testid={`omnibox-option-${flatIndex}`}
                  aria-selected={flatIndex === activeIndex}
                  onMouseEnter={() => onActiveIndexChange(flatIndex)}
                  onClick={() => onSelect(entry)}
                  className={`flex w-full cursor-pointer items-center gap-2 rounded-lg px-2 py-1.5 text-left ${
                    flatIndex === activeIndex ? "bg-atlas-accent-soft" : "hover:bg-white/75"
                  }`}
                >
                  <KindIcon className="h-3.5 w-3.5 shrink-0 text-atlas-accent" aria-hidden="true" />
                  <span className="flex-1 truncate font-medium text-atlas-ink">{entry.label}</span>
                  {entry.sublabel && (
                    <span className="shrink-0 text-[11px] text-atlas-muted">{entry.sublabel}</span>
                  )}
                </button>
              );
            })}
          </div>
        ))
      )}
    </div>
  );
}

interface AtlasOmniboxProps {
  onSelectResult: (result: SearchResultView) => void;
}

export function AtlasOmnibox({ onSelectResult }: AtlasOmniboxProps) {
  const [query, setQuery] = useState("");
  const [open, setOpen] = useState(false);
  const [activeIndex, setActiveIndex] = useState(0);
  const containerRef = useRef<HTMLDivElement | null>(null);
  const debouncedQuery = useDebouncedValue(query, OMNIBOX_DEBOUNCE_MS);
  const searchQuery = debouncedQuery.trim();
  const search = useUnifiedSearch(searchQuery);
  const results = search.data?.results ?? [];
  const showResults = open && searchQuery.length >= MIN_OMNIBOX_QUERY_LENGTH;

  usePopoverDismiss(showResults, containerRef, setOpen);

  const selectResult = (result: SearchResultView) => {
    setOpen(false);
    setQuery("");
    onSelectResult(result);
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (results.length === 0) {
      return;
    }
    if (event.key === "ArrowDown") {
      event.preventDefault();
      setActiveIndex((index) => Math.min(index + 1, results.length - 1));
    } else if (event.key === "ArrowUp") {
      event.preventDefault();
      setActiveIndex((index) => Math.max(index - 1, 0));
    } else if (event.key === "Enter") {
      const activeResult = results[activeIndex];
      if (activeResult) {
        event.preventDefault();
        selectResult(activeResult);
      }
    }
  };

  return (
    <div ref={containerRef} data-testid="atlas-omnibox" className="relative w-full max-w-md">
      <label className="relative flex items-center">
        <Search
          className="pointer-events-none absolute left-3 h-4 w-4 text-atlas-muted"
          aria-hidden="true"
        />
        <input
          type="search"
          role="combobox"
          data-testid="omnibox-input"
          aria-label="Search places, cities, and countries"
          aria-expanded={showResults}
          aria-controls={OMNIBOX_RESULTS_ID}
          aria-activedescendant={
            showResults && results.length > 0 ? `omnibox-option-${activeIndex}` : undefined
          }
          placeholder="Jump to a place, city, region, or country"
          value={query}
          onChange={(event) => {
            setQuery(event.target.value);
            setOpen(true);
            setActiveIndex(0);
          }}
          onKeyDown={handleKeyDown}
          className="h-9 w-full cursor-text rounded-full border border-atlas-border bg-white/75 pr-4 pl-9 text-[13px] text-atlas-ink outline-none focus:border-atlas-accent"
        />
      </label>
      {showResults && (
        <OmniboxListbox
          isLoading={search.isFetching}
          query={searchQuery}
          results={results}
          activeIndex={activeIndex}
          onActiveIndexChange={setActiveIndex}
          onSelect={selectResult}
        />
      )}
    </div>
  );
}
