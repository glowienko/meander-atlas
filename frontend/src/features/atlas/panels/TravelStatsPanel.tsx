import { X } from "lucide-react";
import type { ReactNode } from "react";
import type { AtlasStatsView, PlaceCategory } from "../../../api/client";
import { STATUS_COLORS, withAlpha } from "../map/atlasPalette";
import { categoryLabel } from "../state/atlasLabels";
import {
  type ContinentGroup,
  countVisitedInhabitedContinents,
  groupCountriesByContinent,
  INHABITED_CONTINENT_COUNT,
} from "../state/countryContinents";
import { CountryFlag } from "./CountryFlag";

interface TravelStatsPanelProps {
  stats: AtlasStatsView | undefined;
  isLoading: boolean;
  isError: boolean;
  onClose: () => void;
  onFilterCategory: (categories: readonly PlaceCategory[]) => void;
  onSelectCountry: (countryCode: string) => void;
  importSlot?: ReactNode;
}

const TOP_COUNTRIES_LIMIT = 5;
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

function ExplorationProgressBar({ stats }: { stats: AtlasStatsView }) {
  const total = stats.totalMappedPlaces;
  if (total === 0) {
    return null;
  }
  const visitedWidth = (stats.visitedPlaces / total) * 100;
  const unvisitedWidth = (stats.unvisitedPlaces / total) * 100;
  const triageWidth = (stats.needsTriagePlaces / total) * 100;
  const visitedLabel = Math.round(visitedWidth);
  return (
    <div className="pt-2.5" data-testid="exploration-progress">
      <div className="mb-1 flex items-center justify-between text-[12px]">
        <span className="font-medium text-atlas-ink">Exploration progress</span>
        <span className="font-semibold tabular-nums text-atlas-accent">
          {visitedLabel}% visited
        </span>
      </div>
      <div className="flex h-2 w-full overflow-hidden rounded-full bg-black/8">
        {visitedWidth > 0 && (
          <div className="h-full bg-atlas-accent" style={{ width: `${visitedWidth}%` }} />
        )}
        {unvisitedWidth > 0 && (
          <div
            className="h-full"
            style={{
              width: `${unvisitedWidth}%`,
              backgroundColor: withAlpha(STATUS_COLORS.UNVISITED, 0.75),
            }}
          />
        )}
        {triageWidth > 0 && (
          <div
            className="h-full"
            style={{
              width: `${triageWidth}%`,
              backgroundColor: withAlpha(STATUS_COLORS.NEEDS_TRIAGE, 0.5),
            }}
          />
        )}
      </div>
    </div>
  );
}

function ContinentFlagsSection({
  groups,
  totalCountries,
  onSelectCountry,
}: {
  groups: readonly ContinentGroup[];
  totalCountries: number;
  onSelectCountry: (countryCode: string) => void;
}) {
  return (
    <div className="py-3.5" data-testid="country-flag-row">
      <div className="mb-2 flex items-center justify-between">
        <h3 className="text-[13px] font-semibold text-atlas-muted">Countries by continent</h3>
        <span className="text-[12px] tabular-nums text-atlas-muted">{totalCountries}</span>
      </div>
      {groups.length === 0 ? (
        <p className="text-atlas-muted">No countries saved yet.</p>
      ) : (
        <div className="space-y-3">
          {groups.map((group) => {
            const pct =
              group.totalCountries > 0
                ? Math.round((group.visitedCountries / group.totalCountries) * 100)
                : 0;
            return (
              <div
                key={group.continent}
                data-testid={`continent-group-${group.continent}`}
                className="rounded-xl bg-white/55 px-2.5 py-2"
              >
                <div className="mb-1.5 flex items-center justify-between gap-2 text-[12px]">
                  <span className="font-semibold text-atlas-ink">{group.continent}</span>
                  <span className="tabular-nums text-atlas-muted">
                    {group.visitedCountries}/{group.totalCountries} visited
                  </span>
                </div>
                <div className="mb-2 h-1 w-full overflow-hidden rounded-full bg-black/5">
                  <div
                    className="h-full rounded-full bg-atlas-accent"
                    style={{ width: `${pct}%` }}
                  />
                </div>
                <ul className="flex flex-wrap items-center gap-1.5" aria-label={group.continent}>
                  {group.countries.map((country) => (
                    <li key={country.countryCode}>
                      <button
                        type="button"
                        onClick={() => onSelectCountry(country.countryCode)}
                        title={`${country.countryName} · ${country.visitedPlaces}/${country.totalPlaces} visited`}
                        aria-label={`Focus ${country.countryName}`}
                        className={`inline-flex cursor-pointer items-center justify-center rounded-md p-0.5 transition-all hover:scale-110 hover:bg-atlas-accent-soft focus-visible:outline-2 focus-visible:outline-atlas-accent ${
                          country.visitedPlaces > 0 ? "" : "opacity-45 hover:opacity-95"
                        }`}
                      >
                        <CountryFlag code={country.countryCode} label={country.countryName} />
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}

function TopVisitedCountriesSection({
  countries,
  onSelectCountry,
}: {
  countries: AtlasStatsView["countries"];
  onSelectCountry: (countryCode: string) => void;
}) {
  const topVisited = countries.filter((c) => c.visitedPlaces > 0).slice(0, TOP_COUNTRIES_LIMIT);
  if (topVisited.length === 0) {
    return null;
  }
  const maxVisited = topVisited[0]?.visitedPlaces ?? 1;
  return (
    <div className="py-3.5" data-testid="top-visited-countries">
      <h3 className="mb-2 text-[13px] font-semibold text-atlas-muted">Most visited countries</h3>
      <ul className="space-y-1.5">
        {topVisited.map((country) => {
          const widthPct = Math.max(8, Math.round((country.visitedPlaces / maxVisited) * 100));
          return (
            <li key={country.countryCode}>
              <button
                type="button"
                onClick={() => onSelectCountry(country.countryCode)}
                className="w-full cursor-pointer rounded-lg px-2 py-1.5 text-left transition-colors hover:bg-white/75"
              >
                <div className="flex items-center justify-between gap-2 text-[13px]">
                  <span className="inline-flex min-w-0 items-center gap-1.5 font-medium text-atlas-ink">
                    <CountryFlag code={country.countryCode} decorative className="text-[14px]" />
                    <span className="truncate">{country.countryName}</span>
                  </span>
                  <span className="shrink-0 text-[12px] tabular-nums text-atlas-muted">
                    {country.visitedPlaces}/{country.totalPlaces}
                  </span>
                </div>
                <div className="mt-1 h-1 w-full overflow-hidden rounded-full bg-black/5">
                  <div
                    className="h-full rounded-full bg-atlas-accent/80"
                    style={{ width: `${widthPct}%` }}
                  />
                </div>
              </button>
            </li>
          );
        })}
      </ul>
    </div>
  );
}

export function TravelStatsPanel({
  stats,
  isLoading,
  isError,
  onClose,
  onFilterCategory,
  onSelectCountry,
  importSlot,
}: TravelStatsPanelProps) {
  const continentGroups = stats ? groupCountriesByContinent(stats.countries) : [];
  const visitedContinents = countVisitedInhabitedContinents(continentGroups);

  return (
    <aside
      data-testid="travel-stats-panel"
      aria-label="Travel statistics"
      className="atlas-panel pointer-events-auto fixed top-(--atlas-header-offset) bottom-4 left-4 z-20 flex w-80 max-w-[calc(100vw-2rem)] flex-col overflow-hidden"
    >
      <div className="flex items-center justify-between border-b px-4 py-3 border-atlas-border">
        <h2 className="font-editorial text-lg font-semibold">Travel atlas stats</h2>
        <button
          type="button"
          aria-label="Close travel stats"
          onClick={onClose}
          className="atlas-icon-button"
        >
          <X className="h-4 w-4" aria-hidden="true" />
        </button>
      </div>

      <div className="flex-1 space-y-4 overflow-y-auto px-4 py-3.5 text-[13px]">
        {importSlot}

        {isLoading && <p className="text-atlas-muted">Loading atlas summary...</p>}
        {isError && <p className="text-atlas-danger">Could not load atlas statistics.</p>}

        {stats && (
          <div className="divide-y divide-atlas-border">
            <div className="pb-3.5">
              <div className="grid grid-cols-2 gap-2">
                <StatMetric label="Mapped places" value={stats.totalMappedPlaces} />
                <StatMetric label="Visited" value={stats.visitedPlaces} accent />
                <StatMetric label="Bucket list" value={stats.unvisitedPlaces} />
                <StatMetric label="Needs triage" value={stats.needsTriagePlaces} />
              </div>
              <ExplorationProgressBar stats={stats} />
            </div>

            <div className="py-3.5" data-testid="earth-land-visited">
              <div className="flex items-baseline justify-between gap-2">
                <span className="font-medium">Earth's land visited</span>
                <span className="font-editorial text-xl font-semibold tabular-nums text-atlas-accent">
                  {formatEarthLandPercent(stats.earthLandCoverage.countryVisitedRatio)}
                </span>
              </div>
              <p className="mt-1 text-[12px] leading-relaxed text-atlas-muted">
                of {(stats.earthLandCoverage.earthLandAreaKm2 / 1_000_000).toFixed(2)}M km² land
                (excluding Antarctica) ·{" "}
                {formatEarthLandPercent(stats.earthLandCoverage.admin1VisitedRatio)} by region
              </p>
            </div>

            <div className="space-y-1.5 py-3.5 text-sm">
              <div className="flex items-center justify-between">
                <span className="font-medium">Continents visited</span>
                <span className="font-semibold tabular-nums">
                  {visitedContinents} / {INHABITED_CONTINENT_COUNT}
                </span>
              </div>
              <div className="flex items-center justify-between">
                <span className="font-medium">Countries visited</span>
                <span className="font-semibold tabular-nums">
                  {stats.visitedCountries} / {stats.totalSavedCountries}
                </span>
              </div>
              <div className="flex items-center justify-between">
                <span className="font-medium">Regions visited</span>
                <span className="font-semibold tabular-nums">
                  {stats.visitedAdmin1Regions} / {stats.totalSavedAdmin1Regions}
                </span>
              </div>
            </div>

            <ContinentFlagsSection
              groups={continentGroups}
              totalCountries={stats.countries.length}
              onSelectCountry={onSelectCountry}
            />

            <TopVisitedCountriesSection
              countries={stats.countries}
              onSelectCountry={onSelectCountry}
            />

            <div className="py-3.5">
              <h3 className="mb-2 text-[13px] font-semibold text-atlas-muted">Categories</h3>
              {stats.categories.length === 0 ? (
                <p className="text-atlas-muted">No categorized places yet.</p>
              ) : (
                <ul className="divide-y divide-atlas-border">
                  {stats.categories.map((cat) => {
                    const pct =
                      cat.totalCount > 0
                        ? Math.round((cat.visitedCount / cat.totalCount) * 100)
                        : 0;
                    return (
                      <li key={cat.category}>
                        <button
                          type="button"
                          onClick={() => onFilterCategory([cat.category])}
                          className="w-full cursor-pointer rounded-lg px-2 py-2 text-left transition-colors hover:bg-white/75"
                        >
                          <div className="flex items-center justify-between text-sm font-medium">
                            <span>{categoryLabel(cat.category)}</span>
                            <span className="text-[13px] tabular-nums text-atlas-muted">
                              {cat.visitedCount}/{cat.totalCount}
                            </span>
                          </div>
                          <div className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-black/5">
                            <div
                              className="h-full rounded-full bg-atlas-accent"
                              style={{ width: `${pct}%` }}
                            />
                          </div>
                        </button>
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>

            {stats.topSubcategories.length > 0 && (
              <div className="pt-3.5">
                <h3 className="mb-1.5 text-[13px] font-semibold text-atlas-muted">
                  Top subcategories
                </h3>
                <p className="text-[13px] leading-relaxed text-atlas-ink">
                  {stats.topSubcategories.map((sub, index) => (
                    <span key={`${sub.category}:${sub.subcategory}`} className="tabular-nums">
                      {index > 0 ? " · " : ""}
                      {sub.subcategory} ({sub.totalCount})
                    </span>
                  ))}
                </p>
              </div>
            )}
          </div>
        )}
      </div>
    </aside>
  );
}

function StatMetric({
  label,
  value,
  accent = false,
}: {
  label: string;
  value: number;
  accent?: boolean;
}) {
  return (
    <div className="rounded-xl bg-white/60 px-3 py-2">
      <div className="text-[13px] text-atlas-muted">{label}</div>
      <div
        className={`font-editorial mt-0.5 text-lg font-semibold tabular-nums ${accent ? "text-atlas-accent" : "text-atlas-ink"}`}
      >
        {value.toLocaleString()}
      </div>
    </div>
  );
}
