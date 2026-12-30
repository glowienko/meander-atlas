import { BarChart3, Globe, Home, Map as MapIcon } from "lucide-react";
import type { ReactNode } from "react";
import type { AtlasHealthView } from "../../../api/client";
import { publicAssetUrl } from "../../../demo/demoMode";
import type { AtlasBasemap, AtlasProjection } from "../state/viewState";
import { SegmentedToggle, type SegmentedToggleOption } from "./SegmentedToggle";

interface AtlasHealthPillProps {
  health: AtlasHealthView | undefined;
  isLoading: boolean;
  isError: boolean;
  demoMode?: boolean;
  projection: AtlasProjection;
  onProjectionChange: (projection: AtlasProjection) => void;
  basemap: AtlasBasemap;
  onBasemapChange: (basemap: AtlasBasemap) => void;
  statsOpen: boolean;
  mappedCount?: number;
  onToggleStats: () => void;
  onResetView: () => void;
  extraActions?: ReactNode;
}

const PROJECTION_OPTIONS: readonly SegmentedToggleOption<AtlasProjection>[] = [
  { value: "globe", label: "Globe", Icon: Globe },
  { value: "mercator", label: "2D Map", Icon: MapIcon },
];

const BASEMAP_OPTIONS: readonly SegmentedToggleOption<AtlasBasemap>[] = [
  { value: "atlas", label: "Atlas" },
  { value: "street", label: "Street" },
];

const TOGGLE_CLASS =
  "m-0 flex items-center rounded-full border border-atlas-border p-0.5 text-[13px]";
const TOGGLE_BUTTON_CLASS =
  "inline-flex cursor-pointer items-center gap-1 rounded-full px-2.5 py-1 font-medium text-atlas-muted transition-colors aria-pressed:bg-atlas-accent-soft aria-pressed:text-atlas-accent";

export function AtlasHealthPill({
  health,
  isLoading,
  isError,
  demoMode = false,
  projection,
  onProjectionChange,
  basemap,
  onBasemapChange,
  statsOpen,
  mappedCount,
  onToggleStats,
  onResetView,
  extraActions,
}: AtlasHealthPillProps) {
  const isHealthy = !isLoading && !isError && health?.status === "UP";
  const statusLabel = isLoading
    ? "Checking PostGIS..."
    : isError || !health
      ? "Backend Offline"
      : `${health.status} · PostGIS ${health.postgisVersion}`;
  const statusDotColor = isLoading
    ? "bg-amber-500"
    : isHealthy
      ? "bg-atlas-accent"
      : "bg-atlas-danger";

  return (
    <div className="pointer-events-auto flex flex-wrap items-center justify-center gap-1.5 rounded-full border border-atlas-border bg-atlas-surface px-3 py-1 shadow-sm backdrop-blur-md">
      <div className="flex items-center gap-2 pr-0.5">
        <button
          type="button"
          data-testid="brand-reset-view-button"
          title="Reset to world view"
          onClick={onResetView}
          className="font-editorial inline-flex cursor-pointer items-center gap-1.5 text-base font-semibold tracking-tight transition-opacity hover:opacity-75"
        >
          <img
            src={publicAssetUrl("logo-mark.png")}
            alt=""
            aria-hidden="true"
            width={20}
            height={20}
            className="h-5 w-5 select-none object-contain sm:hidden"
          />
          MeanderAtlas
        </button>
        <span className="h-3.5 w-px bg-atlas-border" aria-hidden="true" />
        {import.meta.env.VITE_DEMO_MODE === "true" && demoMode ? (
          <span
            data-testid="demo-mode-pill"
            className="inline-flex flex-wrap items-center justify-center gap-1 rounded-full bg-atlas-accent-soft/70 px-2 py-0.5 text-[12px] font-medium text-atlas-muted"
          >
            <span className="h-1.5 w-1.5 rounded-full bg-atlas-accent" aria-hidden="true" />
            <span>Interactive Demo · Changes stay in browser ·</span>
            <a
              href="https://github.com/glowienko/meander-atlas"
              target="_blank"
              rel="noopener noreferrer"
              className="font-semibold text-atlas-accent underline-offset-2 hover:underline"
            >
              GitHub
            </a>
          </span>
        ) : (
          <span
            data-testid="atlas-health-status"
            className="inline-flex items-center gap-1.5 text-[13px] font-medium text-atlas-muted"
          >
            <span
              data-testid="atlas-health-dot"
              className={`h-2 w-2 rounded-full ${statusDotColor}`}
              aria-hidden="true"
            />
            {statusLabel}
          </span>
        )}
      </div>

      <SegmentedToggle
        ariaLabel="Map projection"
        value={projection}
        options={PROJECTION_OPTIONS}
        onChange={onProjectionChange}
        className={TOGGLE_CLASS}
        buttonClassName={() => TOGGLE_BUTTON_CLASS}
      />
      <SegmentedToggle
        ariaLabel="Map basemap"
        value={basemap}
        options={BASEMAP_OPTIONS}
        onChange={onBasemapChange}
        className={TOGGLE_CLASS}
        buttonClassName={() => TOGGLE_BUTTON_CLASS}
      />

      <button
        type="button"
        data-testid="reset-view-button"
        onClick={onResetView}
        className="atlas-pill"
      >
        <Home className="h-3.5 w-3.5" aria-hidden="true" />
        Reset view
      </button>

      <button
        type="button"
        data-testid="toggle-stats-button"
        title="Open travel statistics and sync status"
        onClick={onToggleStats}
        aria-pressed={statsOpen}
        className={`atlas-pill font-semibold ${
          statsOpen
            ? "border-atlas-accent bg-atlas-accent text-white hover:bg-atlas-accent/90"
            : "border-atlas-accent/35 bg-atlas-accent-soft text-atlas-accent"
        }`}
      >
        <BarChart3 className="h-3.5 w-3.5" aria-hidden="true" />
        <span>Stats</span>
        {mappedCount !== undefined && (
          <span
            className={`rounded-full px-1.5 text-[11px] tabular-nums ${
              statsOpen ? "bg-white/20 text-white" : "bg-atlas-accent/15"
            }`}
          >
            {mappedCount.toLocaleString()}
          </span>
        )}
      </button>

      {extraActions}
    </div>
  );
}
