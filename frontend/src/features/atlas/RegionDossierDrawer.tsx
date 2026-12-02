import { CheckCircle2, ChevronRight, MapPin, X } from "lucide-react";
import type { AtlasPlaceView, RegionDossierView, RegionLevel, VisitStatus } from "../../api/client";
import { categoryLabel, derivedRoleLabel, visitStatusLabel } from "./atlasLabels";
import { INK, STATUS_COLORS, withAlpha } from "./atlasPalette";
import { CountryFlag } from "./CountryFlag";

interface RegionDossierDrawerProps {
  dossier: RegionDossierView | undefined;
  isLoading: boolean;
  isError: boolean;
  isMutating: boolean;
  activeFilterCount?: number;
  onClearFilters: () => void;
  onResetView: () => void;
  onClose: () => void;
  onSelectRegion: (level: RegionLevel, code: string) => void;
  onSelectPlace: (place: AtlasPlaceView) => void;
  onToggleVisitStatus: (place: AtlasPlaceView, nextStatus: VisitStatus) => void;
  onOpenBulkVisit: (places: AtlasPlaceView[], title: string) => void;
}

const RING_RADIUS = 24;
const RING_CIRCUMFERENCE = 2 * Math.PI * RING_RADIUS;

export function RegionDossierDrawer({
  dossier,
  isLoading,
  isError,
  isMutating,
  activeFilterCount,
  onClearFilters,
  onResetView,
  onClose,
  onSelectRegion,
  onSelectPlace,
  onToggleVisitStatus,
  onOpenBulkVisit,
}: RegionDossierDrawerProps) {
  const region = dossier?.region;
  const pct = region ? Math.round(region.completionRatio * 100) : 0;
  const dashOffset = RING_CIRCUMFERENCE * (1 - (region?.completionRatio ?? 0));
  const unvisitedCandidates =
    dossier?.places.filter((place) => place.visitStatus !== "VISITED") ?? [];

  return (
    <aside
      data-testid="region-dossier-drawer"
      aria-label="Region dossier"
      className="atlas-panel pointer-events-auto fixed top-28 right-4 bottom-4 z-20 flex w-[23rem] max-w-[calc(100vw-2rem)] flex-col overflow-hidden"
    >
      <div className="flex items-start justify-between gap-2 border-b px-4 py-3.5 border-atlas-border">
        <div className="min-w-0">
          <div className="flex items-center gap-1 text-[13px] font-medium text-atlas-muted">
            <button type="button" onClick={onResetView} className="cursor-pointer hover:underline">
              World
            </button>
            {region && region.level === "ADMIN1" && (
              <>
                <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
                <button
                  type="button"
                  onClick={() => onSelectRegion("COUNTRY", region.countryCode)}
                  className="cursor-pointer hover:underline"
                >
                  {region.countryCode}
                </button>
              </>
            )}
            {region && (
              <>
                <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
                <span>{region.code}</span>
              </>
            )}
          </div>
          <DossierTitle region={region} isLoading={isLoading} />
        </div>

        <button
          type="button"
          aria-label="Close region dossier"
          onClick={onClose}
          className="atlas-icon-button"
        >
          <X className="h-4 w-4" aria-hidden="true" />
        </button>
      </div>

      <div className="flex-1 overflow-y-auto px-4 py-3.5">
        {isError && <p className="text-[13px] text-atlas-danger">Could not load region dossier.</p>}

        {activeFilterCount !== undefined && (
          <div
            data-testid="dossier-filter-notice"
            className="mb-3 flex items-center justify-between gap-2 rounded-xl border px-3 py-2 text-[12px]"
            style={{
              borderColor: withAlpha(STATUS_COLORS.UNVISITED, 0.35),
              backgroundColor: withAlpha(STATUS_COLORS.UNVISITED, 0.08),
              color: "#7c3b19",
            }}
          >
            <span>
              Map filter active ({activeFilterCount} pin{activeFilterCount === 1 ? "" : "s"} shown)
            </span>
            <button
              type="button"
              onClick={onClearFilters}
              className="shrink-0 cursor-pointer font-semibold underline"
            >
              Show all
            </button>
          </div>
        )}

        {dossier && region && (
          <div className="divide-y divide-atlas-border">
            <div className="flex items-center gap-3.5 rounded-xl bg-white/55 p-3">
              <svg
                data-testid="region-completion-ring"
                width="60"
                height="60"
                viewBox="0 0 60 60"
                className="shrink-0"
                aria-hidden="true"
              >
                <circle
                  cx="30"
                  cy="30"
                  r={RING_RADIUS}
                  fill="none"
                  stroke={withAlpha(INK, 0.1)}
                  strokeWidth="5"
                />
                <circle
                  cx="30"
                  cy="30"
                  r={RING_RADIUS}
                  fill="none"
                  stroke={STATUS_COLORS.VISITED}
                  strokeWidth="5"
                  strokeLinecap="round"
                  strokeDasharray={RING_CIRCUMFERENCE}
                  strokeDashoffset={dashOffset}
                  transform="rotate(-90 30 30)"
                />
                <text x="30" y="34" textAnchor="middle" fontSize="12" fontWeight="600" fill={INK}>
                  {pct}%
                </text>
              </svg>

              <div className="min-w-0 flex-1">
                <div className="text-sm font-semibold tabular-nums">
                  {region.visitedPlaces} of {region.totalPlaces} visited ({pct}%)
                </div>
                <div className="mt-0.5 text-[13px] text-atlas-muted">
                  {region.unvisitedPlaces} bucket list · {region.needsTriagePlaces} triage
                </div>
                {unvisitedCandidates.length > 0 && (
                  <button
                    type="button"
                    data-testid="dossier-bulk-visit-button"
                    disabled={isMutating}
                    onClick={() =>
                      onOpenBulkVisit(unvisitedCandidates, `Mark ${region.name} places visited`)
                    }
                    className="atlas-pill-solid mt-2 gap-1"
                  >
                    <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
                    Mark {unvisitedCandidates.length} unvisited as visited
                  </button>
                )}
              </div>
            </div>

            {dossier.childRegions.length > 0 && (
              <div className="py-3.5">
                <h3 className="mb-2 text-[13px] font-semibold text-atlas-muted">
                  Select region ({dossier.childRegions.length})
                </h3>
                <div className="flex flex-wrap gap-1.5">
                  {dossier.childRegions.map((child) => (
                    <button
                      key={child.id}
                      type="button"
                      onClick={() => onSelectRegion("ADMIN1", child.code)}
                      className="cursor-pointer rounded-full border bg-white/75 px-2.5 py-1 text-[13px] tabular-nums transition-colors border-atlas-border hover:border-atlas-accent"
                    >
                      <ChildRegionFlag
                        childCountryCode={child.countryCode}
                        countryCode={region.countryCode}
                      />
                      {child.name} ({child.visitedPlaces}/{child.totalPlaces})
                    </button>
                  ))}
                </div>
              </div>
            )}

            <div className="pt-3.5">
              <h3 className="mb-1.5 text-[13px] font-semibold text-atlas-muted">
                Saved places ({dossier.places.length})
              </h3>
              {dossier.places.length === 0 ? (
                <p className="text-[13px] text-atlas-muted">
                  No mapped places saved in this region yet.
                </p>
              ) : (
                <ul className="divide-y divide-atlas-border">
                  {dossier.places.map((place) => {
                    const nextStatus: VisitStatus =
                      place.visitStatus === "VISITED" ? "UNVISITED" : "VISITED";
                    const firstNote = place.memberships.find((m) => m.note)?.note;
                    return (
                      <li key={place.id} className="py-2.5">
                        <div className="flex items-start justify-between gap-2">
                          <button
                            type="button"
                            onClick={() => onSelectPlace(place)}
                            className="min-w-0 flex-1 cursor-pointer text-left text-sm font-semibold hover:underline"
                          >
                            {place.canonicalName}
                          </button>
                          <button
                            type="button"
                            disabled={isMutating}
                            onClick={() => onToggleVisitStatus(place, nextStatus)}
                            className={`atlas-pill shrink-0 px-2.5 py-0.5 ${place.visitStatus === "VISITED" ? "text-atlas-accent" : ""}`}
                          >
                            {place.visitStatus === "VISITED" ? "Visited ✓" : "Mark visited"}
                          </button>
                        </div>

                        <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[13px] text-atlas-muted">
                          <span>{categoryLabel(place.category)}</span>
                          {place.subcategory && <span>· {place.subcategory}</span>}
                          <span>· {derivedRoleLabel(place.derivedRole)}</span>
                          <span>· {visitStatusLabel(place.visitStatus)}</span>
                        </div>

                        {place.cityName && (
                          <div className="mt-1 flex items-center gap-1 text-[13px] text-atlas-muted">
                            <MapPin className="h-3.5 w-3.5" aria-hidden="true" />
                            <span>{place.cityName}</span>
                          </div>
                        )}

                        {firstNote && (
                          <p className="mt-1 line-clamp-2 text-[13px] italic text-atlas-muted">
                            {firstNote}
                          </p>
                        )}
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>
          </div>
        )}
      </div>
    </aside>
  );
}

function ChildRegionFlag({
  childCountryCode,
  countryCode,
}: {
  childCountryCode: string;
  countryCode: string;
}) {
  return childCountryCode === countryCode ? (
    <CountryFlag code={childCountryCode} decorative className="mr-1.5 text-[15px]" />
  ) : null;
}

function DossierTitle({
  region,
  isLoading,
}: {
  region: RegionDossierView["region"] | undefined;
  isLoading: boolean;
}) {
  return (
    <div className="mt-0.5 flex min-w-0 items-center gap-2">
      {region && (
        <span data-testid="dossier-country-flag" className="inline-flex">
          <CountryFlag
            code={region.countryCode}
            label={region.level === "COUNTRY" ? region.name : undefined}
            className="text-[17px]"
          />
        </span>
      )}
      <h2 className="font-editorial truncate text-lg font-semibold">
        {isLoading ? "Loading region..." : (region?.name ?? "Region dossier")}
      </h2>
    </div>
  );
}
