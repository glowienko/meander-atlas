import { Building2, Compass, Globe2, Loader2, Map as MapIcon, MapPin, X } from "lucide-react";
import { type KeyboardEvent, type RefObject, useEffect, useMemo, useRef, useState } from "react";
import type { SearchKind, SearchResultView } from "../../api/client";
import { MIN_OMNIBOX_QUERY_LENGTH, useUnifiedSearch } from "./useAtlasQueries";
import { usePopoverDismiss } from "./usePopoverDismiss";

const OMNIBOX_DEBOUNCE_MS = 200;
const OMNIBOX_RESULTS_ID = "omnibox-results";
const TWO_GROUP_VISIBLE_LIMIT = 4;
const MANY_GROUP_VISIBLE_LIMIT = 3;
const NO_RESULTS: readonly SearchResultView[] = Object.freeze([]);

const KIND_HEADINGS: Readonly<Record<SearchKind, string>> = {
  PLACE: "Saved places",
  CITY: "Cities",
  ADMIN1: "Regions",
  COUNTRY: "Countries",
};

const KIND_ICONS: Readonly<Record<SearchKind, typeof MapPin>> = {
  PLACE: MapPin,
  CITY: Building2,
  ADMIN1: MapIcon,
  COUNTRY: Globe2,
};

interface DisplayGroup {
  kind: SearchKind;
  visibleEntries: readonly SearchResultView[];
  hiddenCount: number;
}

function useDebouncedValue<T>(value: T, delayMs: number): T {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(value), delayMs);
    return () => window.clearTimeout(timer);
  }, [value, delayMs]);
  return debounced;
}

function isEditableElement(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) {
    return false;
  }
  const tag = target.tagName;
  return tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT" || target.isContentEditable;
}

export function omniboxResultGroups(results: readonly SearchResultView[]) {
  const kinds = [...new Set(results.map((result) => result.kind))];
  return kinds.map((kind) => ({
    kind,
    entries: results.filter((result) => result.kind === kind),
  }));
}

function buildDisplayGroups(
  results: readonly SearchResultView[],
  expandedKinds: ReadonlySet<SearchKind>,
): DisplayGroup[] {
  const groups = omniboxResultGroups(results);
  const limit =
    groups.length > 2
      ? MANY_GROUP_VISIBLE_LIMIT
      : groups.length === 2
        ? TWO_GROUP_VISIBLE_LIMIT
        : Number.POSITIVE_INFINITY;
  return groups.map((group) => {
    const capped = !expandedKinds.has(group.kind) && group.entries.length > limit;
    const visibleEntries = capped ? group.entries.slice(0, limit) : group.entries;
    return {
      kind: group.kind,
      visibleEntries,
      hiddenCount: group.entries.length - visibleEntries.length,
    };
  });
}

interface OmniboxListboxProps {
  isLoading: boolean;
  isError: boolean;
  query: string;
  groups: readonly DisplayGroup[];
  visibleEntries: readonly SearchResultView[];
  activeIndex: number;
  onActiveIndexChange: (index: number) => void;
  onExpandKind: (kind: SearchKind) => void;
  onSelect: (result: SearchResultView) => void;
}

function OmniboxListbox({
  isLoading,
  isError,
  query,
  groups,
  visibleEntries,
  activeIndex,
  onActiveIndexChange,
  onExpandKind,
  onSelect,
}: OmniboxListboxProps) {
  return (
    <div
      id={OMNIBOX_RESULTS_ID}
      role="listbox"
      data-testid="omnibox-results"
      aria-label="Search results"
      className="absolute top-11 left-0 z-50 max-h-[30rem] w-full overflow-y-auto rounded-2xl border border-atlas-border bg-[rgba(250,249,246,0.97)] p-2 text-left text-[13px] shadow-xl backdrop-blur-md"
    >
      {isLoading ? (
        <p className="flex items-center gap-2 px-2 py-2 text-atlas-muted" role="status">
          <Loader2 className="h-3.5 w-3.5 animate-spin text-atlas-accent" aria-hidden="true" />
          Searching…
        </p>
      ) : isError ? (
        <p className="px-2 py-2 text-atlas-danger" role="status">
          Could not search right now.
        </p>
      ) : visibleEntries.length === 0 ? (
        <p className="px-2 py-2 text-atlas-muted" role="status">
          No matches for “{query}”
        </p>
      ) : (
        groups.map((group) => (
          <div
            key={group.kind}
            className="not-first:mt-1 not-first:border-t not-first:border-atlas-border/60 not-first:pt-1"
          >
            <p className="px-2 pt-1 pb-1 text-[11px] font-semibold tracking-wide text-atlas-muted uppercase">
              {KIND_HEADINGS[group.kind]}
            </p>
            {group.visibleEntries.map((entry) => {
              const flatIndex = visibleEntries.indexOf(entry);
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
                    flatIndex === activeIndex ? "bg-atlas-accent-soft" : "hover:bg-black/5"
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
            {group.hiddenCount > 0 && (
              <button
                type="button"
                data-testid={`omnibox-expand-${group.kind}`}
                onClick={() => onExpandKind(group.kind)}
                className="mt-0.5 w-full cursor-pointer rounded-lg px-2 py-1 text-left text-[12px] font-medium text-atlas-accent hover:bg-atlas-accent-soft/60"
              >
                Show {group.hiddenCount} more {KIND_HEADINGS[group.kind].toLowerCase()}
              </button>
            )}
          </div>
        ))
      )}
    </div>
  );
}

function useSlashFocusShortcut(inputRef: RefObject<HTMLInputElement | null>): void {
  useEffect(() => {
    const focusOnSlash = (event: globalThis.KeyboardEvent) => {
      if (
        event.key === "/" &&
        !event.metaKey &&
        !event.ctrlKey &&
        !event.altKey &&
        !isEditableElement(event.target)
      ) {
        event.preventDefault();
        inputRef.current?.focus();
      }
    };
    window.addEventListener("keydown", focusOnSlash);
    return () => window.removeEventListener("keydown", focusOnSlash);
  }, [inputRef]);
}

function nextIndexForKey(key: string, current: number, count: number): number | null {
  if (key === "ArrowDown") {
    return Math.min(current + 1, count - 1);
  }
  if (key === "ArrowUp") {
    return Math.max(current - 1, 0);
  }
  return null;
}

interface AtlasOmniboxProps {
  onSelectResult: (result: SearchResultView) => void;
}

export function AtlasOmnibox({ onSelectResult }: AtlasOmniboxProps) {
  const [query, setQuery] = useState("");
  const [open, setOpen] = useState(false);
  const [activeIndex, setActiveIndex] = useState(0);
  const [expandedKinds, setExpandedKinds] = useState<ReadonlySet<SearchKind>>(() => new Set());
  const containerRef = useRef<HTMLDivElement | null>(null);
  const inputRef = useRef<HTMLInputElement | null>(null);
  const trimmedQuery = query.trim();
  const debouncedQuery = useDebouncedValue(query, OMNIBOX_DEBOUNCE_MS);
  const searchQuery = debouncedQuery.trim();
  const isDebouncing = trimmedQuery !== searchQuery;
  const search = useUnifiedSearch(searchQuery);
  const results = isDebouncing ? NO_RESULTS : (search.data?.results ?? NO_RESULTS);
  const showResults = open && trimmedQuery.length >= MIN_OMNIBOX_QUERY_LENGTH;
  const isLoading = isDebouncing || search.isFetching;
  const isError = !isDebouncing && search.isError;
  const displayGroups = useMemo(
    () => buildDisplayGroups(results, expandedKinds),
    [results, expandedKinds],
  );
  const visibleEntries = useMemo(
    () => displayGroups.flatMap((group) => group.visibleEntries),
    [displayGroups],
  );
  const clampedActiveIndex =
    visibleEntries.length === 0 ? 0 : Math.min(activeIndex, visibleEntries.length - 1);

  usePopoverDismiss(showResults, containerRef, setOpen);
  useSlashFocusShortcut(inputRef);

  const selectResult = (result: SearchResultView) => {
    setOpen(false);
    setQuery("");
    setExpandedKinds(new Set());
    onSelectResult(result);
  };

  const clearQuery = () => {
    setQuery("");
    setOpen(false);
    setActiveIndex(0);
    setExpandedKinds(new Set());
    inputRef.current?.focus();
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (!showResults) {
      if (event.key === "ArrowDown" && trimmedQuery.length >= MIN_OMNIBOX_QUERY_LENGTH) {
        event.preventDefault();
        setOpen(true);
      }
      return;
    }
    if (isLoading || visibleEntries.length === 0) {
      return;
    }
    const nextIndex = nextIndexForKey(event.key, clampedActiveIndex, visibleEntries.length);
    if (nextIndex !== null) {
      event.preventDefault();
      setActiveIndex(nextIndex);
      return;
    }
    const activeResult = event.key === "Enter" ? visibleEntries[clampedActiveIndex] : undefined;
    if (activeResult) {
      event.preventDefault();
      selectResult(activeResult);
    }
  };

  return (
    <div ref={containerRef} data-testid="atlas-omnibox" className="relative w-full max-w-lg">
      <div className="flex h-10 items-center gap-2 rounded-full border border-atlas-border bg-[rgba(250,249,246,0.96)] pr-2.5 pl-2 shadow-md backdrop-blur-md transition-colors focus-within:border-atlas-accent focus-within:ring-2 focus-within:ring-atlas-accent/15">
        <span className="inline-flex shrink-0 items-center gap-1 rounded-full bg-atlas-accent-soft px-2 py-0.5 text-[11px] font-semibold tracking-wide text-atlas-accent uppercase">
          <Compass className="h-3.5 w-3.5" aria-hidden="true" />
          Go to
        </span>
        <input
          ref={inputRef}
          type="text"
          role="combobox"
          data-testid="omnibox-input"
          aria-label="Go to place, city, region, or country"
          aria-expanded={showResults}
          aria-controls={OMNIBOX_RESULTS_ID}
          aria-activedescendant={
            showResults && !isLoading && visibleEntries.length > 0
              ? `omnibox-option-${clampedActiveIndex}`
              : undefined
          }
          placeholder="Jump to any place, city, region, or country…"
          value={query}
          onFocus={() => {
            if (trimmedQuery.length >= MIN_OMNIBOX_QUERY_LENGTH) {
              setOpen(true);
            }
          }}
          onClick={() => {
            if (trimmedQuery.length >= MIN_OMNIBOX_QUERY_LENGTH) {
              setOpen(true);
            }
          }}
          onChange={(event) => {
            setQuery(event.target.value);
            setOpen(true);
            setActiveIndex(0);
            setExpandedKinds(new Set());
          }}
          onKeyDown={handleKeyDown}
          className="h-full min-w-0 flex-1 bg-transparent text-[13px] text-atlas-ink placeholder:text-atlas-muted/80 outline-none"
        />
        {query.length > 0 ? (
          <button
            type="button"
            data-testid="omnibox-clear"
            aria-label="Clear jump search"
            onClick={clearQuery}
            className="atlas-icon-button shrink-0"
          >
            <X className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        ) : (
          <kbd className="hidden shrink-0 rounded-md border border-atlas-border bg-white/80 px-1.5 py-0.5 font-sans text-[11px] font-medium text-atlas-muted sm:inline-flex">
            /
          </kbd>
        )}
      </div>
      {showResults && (
        <OmniboxListbox
          isLoading={isLoading}
          isError={isError}
          query={trimmedQuery}
          groups={displayGroups}
          visibleEntries={visibleEntries}
          activeIndex={clampedActiveIndex}
          onActiveIndexChange={setActiveIndex}
          onExpandKind={(kind) => setExpandedKinds((previous) => new Set([...previous, kind]))}
          onSelect={selectResult}
        />
      )}
    </div>
  );
}
