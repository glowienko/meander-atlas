import { CheckCircle2, FolderSync, Loader2, Sparkles } from "lucide-react";
import { Fragment } from "react";
import type { ImportStatusView } from "../../api/client";

interface ImportStatusBadgeProps {
  mappedCount: number;
  status: ImportStatusView | undefined;
}

const ENRICHMENT_TOOLTIP =
  "Background enrichment automatically refines approximate pins, categories, cities, photos, and coordinate-only names using OpenStreetMap and Wikimedia.";

function Count({ value }: { value: number }) {
  return <strong className="text-atlas-ink">{value}</strong>;
}

interface EnrichmentLineState {
  enrichmentRunning: boolean;
  remainingCount: number;
  mappedCount: number;
}

const ENRICHMENT_STATUS_LINES: readonly {
  when: (state: EnrichmentLineState) => boolean;
  icon: typeof Loader2;
  iconClass: string;
  textClass: string;
  label: (state: EnrichmentLineState) => string;
}[] = [
  {
    when: (state) => state.enrichmentRunning,
    icon: Loader2,
    iconClass: "h-3 w-3 animate-spin",
    textClass: "font-medium text-atlas-accent",
    label: (state) => `Enrichment in progress · ${state.remainingCount} left`,
  },
  {
    when: (state) => state.remainingCount > 0,
    icon: Sparkles,
    iconClass: "h-3 w-3",
    textClass: "text-atlas-muted",
    label: (state) => `Enrichment queued · ${state.remainingCount} left`,
  },
  {
    when: (state) => state.mappedCount > 0,
    icon: CheckCircle2,
    iconClass: "h-3 w-3 text-atlas-accent",
    textClass: "text-atlas-muted",
    label: (state) => `All ${state.mappedCount.toLocaleString("en-US")} places up to date`,
  },
];

function EnrichmentStatusLine({
  mappedCount,
  enrichmentRunning,
  remainingCount,
}: {
  mappedCount: number;
  enrichmentRunning: boolean;
  remainingCount: number;
}) {
  const state = { enrichmentRunning, remainingCount, mappedCount };
  const active = ENRICHMENT_STATUS_LINES.find((entry) => entry.when(state));
  if (!active) {
    return null;
  }
  const Icon = active.icon;
  return (
    <p
      data-testid="enrichment-status-indicator"
      title={ENRICHMENT_TOOLTIP}
      className={`inline-flex items-center gap-1.5 text-[12px] ${active.textClass} tabular-nums`}
    >
      <Icon className={active.iconClass} aria-hidden="true" />
      {active.label(state)}
    </p>
  );
}

const ENRICHMENT_SUMMARY_PARTS: readonly {
  count: (status: ImportStatusView) => number;
  label: string;
}[] = [
  { count: (status) => status.approximatePlaceCount, label: "approximate" },
  { count: (status) => status.failedOrUnresolvableCount, label: "skipped" },
  { count: (status) => status.retryableFailureCount, label: "retry queued" },
];

function EnrichmentSummaryLine({ status }: { status: ImportStatusView }) {
  const parts = ENRICHMENT_SUMMARY_PARTS.filter((part) => part.count(status) > 0);
  if (status.enrichedPlaceCount === 0 && parts.length === 0) {
    return null;
  }
  return (
    <p data-testid="enrichment-progress-summary" className="text-[12px] tabular-nums">
      <Count value={status.enrichedPlaceCount} /> enriched
      {parts.map((part) => (
        <Fragment key={part.label}>
          {" · "}
          <Count value={part.count(status)} /> {part.label}
        </Fragment>
      ))}
    </p>
  );
}

export function ImportStatusBadge({ mappedCount, status }: ImportStatusBadgeProps) {
  const pendingCoordCount =
    status?.pendingCoordinateLookupCount ?? status?.pendingResolutionCount ?? 0;
  const pendingEnrichmentCount = status?.pendingEnrichmentCount ?? 0;
  const remainingCount = pendingEnrichmentCount + pendingCoordCount;
  const enrichmentRunning = status?.enrichmentRunning ?? false;
  const accounts = status?.accounts ?? [];

  return (
    <div
      data-testid="import-status-badge"
      className="space-y-2 rounded-xl bg-white/60 p-3 text-[13px] text-atlas-muted"
    >
      <div className="flex items-center justify-between gap-2">
        <span className="inline-flex items-center gap-1.5 text-sm font-semibold text-atlas-ink">
          <FolderSync className="h-3.5 w-3.5" aria-hidden="true" />
          Local Takeout sync
        </span>
        <span className="tabular-nums">
          {status?.completedBatches ?? 0} batch{status?.completedBatches === 1 ? "" : "es"}
        </span>
      </div>

      <p className="tabular-nums">
        <Count value={mappedCount} /> mapped
        {pendingCoordCount > 0 && (
          <Fragment>
            {" · "}
            <Count value={pendingCoordCount} /> awaiting coordinates
          </Fragment>
        )}
      </p>

      <EnrichmentStatusLine
        mappedCount={mappedCount}
        enrichmentRunning={enrichmentRunning}
        remainingCount={remainingCount}
      />

      {status && <EnrichmentSummaryLine status={status} />}

      {accounts.length >= 2 && <p>Accounts: {accounts.join(" · ")}</p>}
    </div>
  );
}
