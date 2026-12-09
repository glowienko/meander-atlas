import {
  CheckCircle2,
  Compass,
  ExternalLink,
  Quote,
  RotateCcw,
  Star,
  Trash2,
  X,
} from "lucide-react";
import { useState } from "react";
import type {
  AtlasPlaceView,
  ListFacetView,
  PlaceCategory,
  PlaceListEntryRequest,
  VisitStatus,
} from "../../../api/client";
import { PlaceListEditor } from "../lists/PlaceListEditor";
import { STATUS_COLORS, withAlpha } from "../map/atlasPalette";
import {
  CATEGORY_OPTIONS,
  derivedRoleLabel,
  visitSourceLabel,
  visitStatusLabel,
} from "../state/atlasLabels";

interface PlaceDetailCardProps {
  place: AtlasPlaceView;
  lists: readonly ListFacetView[];
  isMutating: boolean;
  offsetForStats?: boolean;
  onClose: () => void;
  onUpdateVisitStatus: (place: AtlasPlaceView, nextStatus: VisitStatus) => void;
  onUpdateCategory: (place: AtlasPlaceView, nextCategory: PlaceCategory) => void;
  onUpdateNote: (place: AtlasPlaceView, personalNote: string) => void;
  onUpdateLists: (place: AtlasPlaceView, lists: PlaceListEntryRequest[]) => void;
  onDeletePlace?: (place: AtlasPlaceView) => void;
}

const VISIT_DATE_FORMATTER = new Intl.DateTimeFormat("en", {
  month: "short",
  year: "numeric",
  timeZone: "UTC",
});

function formatIsoMonthYear(raw: string | undefined): string | null {
  if (!raw || raw.trim().length === 0) {
    return null;
  }
  const parsed = new Date(raw);
  if (Number.isNaN(parsed.getTime())) {
    return null;
  }
  return VISIT_DATE_FORMATTER.format(parsed);
}

export function formatVisitDates(
  firstVisitedAt: string | undefined,
  lastVisitedAt: string | undefined,
): string | null {
  const firstLabel = formatIsoMonthYear(firstVisitedAt);
  const lastLabel = formatIsoMonthYear(lastVisitedAt);
  if (!firstLabel && !lastLabel) {
    return null;
  }
  if (firstLabel && lastLabel && firstLabel !== lastLabel) {
    return `First ${firstLabel} · Last ${lastLabel}`;
  }
  return `Visited ${firstLabel ?? lastLabel}`;
}

function PlaceDeleteConfirmBar({
  isMutating,
  onCancel,
  onConfirm,
}: {
  isMutating: boolean;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  return (
    <div
      data-testid="place-delete-confirm-bar"
      className="mt-2.5 flex items-center justify-between gap-2 rounded-xl border border-atlas-danger/30 bg-red-50/75 px-3 py-2 text-[12px]"
    >
      <span className="font-medium text-atlas-danger">Delete this place permanently?</span>
      <div className="flex items-center gap-1.5">
        <button
          type="button"
          disabled={isMutating}
          onClick={onCancel}
          className="atlas-pill h-7 bg-white px-2 text-[12px]"
        >
          Cancel
        </button>
        <button
          type="button"
          data-testid="place-delete-confirm"
          disabled={isMutating}
          onClick={onConfirm}
          className="inline-flex h-7 cursor-pointer items-center rounded-full bg-atlas-danger px-2.5 text-[12px] font-semibold text-white hover:opacity-90 disabled:opacity-50"
        >
          Delete
        </button>
      </div>
    </div>
  );
}

interface PlaceCardFooterProps {
  place: AtlasPlaceView;
  isMutating: boolean;
  safeExternalUrl: string | undefined;
  confirmingDelete: boolean;
  onUpdateVisitStatus: (place: AtlasPlaceView, nextStatus: VisitStatus) => void;
  onToggleDeleteConfirm: () => void;
  onDeletePlace?: (place: AtlasPlaceView) => void;
}

function PlaceCardFooter({
  place,
  isMutating,
  safeExternalUrl,
  confirmingDelete,
  onUpdateVisitStatus,
  onToggleDeleteConfirm,
  onDeletePlace,
}: PlaceCardFooterProps) {
  return (
    <>
      <div className="mt-3 flex items-center justify-between gap-2">
        {place.visitStatus === "VISITED" ? (
          <button
            type="button"
            disabled={isMutating}
            onClick={() => onUpdateVisitStatus(place, "UNVISITED")}
            className="atlas-pill bg-white/80 py-1.5"
          >
            <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
            Mark Unvisited
          </button>
        ) : (
          <button
            type="button"
            disabled={isMutating}
            onClick={() => onUpdateVisitStatus(place, "VISITED")}
            className="atlas-pill-solid py-1.5"
          >
            <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
            {place.visitStatus === "NEEDS_TRIAGE" ? "Confirm Visited" : "Mark Visited"}
          </button>
        )}

        <div className="flex items-center gap-2">
          {safeExternalUrl && (
            <a
              href={safeExternalUrl}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1 text-[13px] font-medium hover:underline text-atlas-accent"
            >
              Google Maps
              <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
            </a>
          )}
          {onDeletePlace && (
            <button
              type="button"
              data-testid="place-delete-button"
              aria-label="Delete place"
              title="Delete place"
              disabled={isMutating}
              onClick={onToggleDeleteConfirm}
              className="atlas-icon-button text-atlas-muted hover:bg-red-50 hover:text-atlas-danger disabled:opacity-40"
            >
              <Trash2 className="h-4 w-4" aria-hidden="true" />
            </button>
          )}
        </div>
      </div>

      {confirmingDelete && onDeletePlace && (
        <PlaceDeleteConfirmBar
          isMutating={isMutating}
          onCancel={onToggleDeleteConfirm}
          onConfirm={() => onDeletePlace(place)}
        />
      )}
    </>
  );
}

function PlacePhotoBanner({ place }: { place: AtlasPlaceView }) {
  const [failedPhotoUrl, setFailedPhotoUrl] = useState<string | null>(null);
  const safePhotoUrl =
    place.photoUrl && /^https:\/\//i.test(place.photoUrl) && failedPhotoUrl !== place.photoUrl
      ? place.photoUrl
      : null;
  if (!safePhotoUrl) {
    return null;
  }
  const isWikimediaPhoto = /^https:\/\/upload\.wikimedia\.org\//i.test(safePhotoUrl);
  return (
    <div
      data-testid="place-photo-banner"
      className="relative h-36 w-full overflow-hidden bg-black/5"
    >
      <img
        src={safePhotoUrl}
        alt={place.canonicalName}
        loading="lazy"
        decoding="async"
        onError={() => setFailedPhotoUrl(safePhotoUrl)}
        className="h-full w-full object-cover"
      />
      {isWikimediaPhoto && (
        <span className="absolute right-2 bottom-2 rounded-full bg-black/55 px-2 py-0.5 text-[10px] font-medium text-white backdrop-blur-xs">
          Wikimedia
        </span>
      )}
    </div>
  );
}

function PlaceCardHeader({
  place,
  isApproxLocation,
  locationSummary,
  onClose,
}: {
  place: AtlasPlaceView;
  isApproxLocation: boolean;
  locationSummary: string;
  onClose: () => void;
}) {
  return (
    <div className="flex items-start justify-between gap-2">
      <div className="min-w-0">
        <h3 className="font-editorial text-lg font-semibold leading-snug">{place.canonicalName}</h3>
        <p className="mt-0.5 text-[13px] text-atlas-muted">{locationSummary}</p>
        {isApproxLocation && (
          <span
            data-testid="place-approx-location-badge"
            className="mt-1.5 inline-flex items-center gap-1 rounded-full border px-2 py-0.5 text-[11px] font-medium"
            style={{
              borderColor: withAlpha(STATUS_COLORS.UNVISITED, 0.35),
              backgroundColor: withAlpha(STATUS_COLORS.UNVISITED, 0.08),
              color: "#9a4a20",
            }}
          >
            <Compass className="h-3 w-3" aria-hidden="true" />
            Approximate location
          </span>
        )}
      </div>

      <button
        type="button"
        aria-label="Close place details"
        onClick={onClose}
        className="atlas-icon-button"
      >
        <X className="h-4 w-4" aria-hidden="true" />
      </button>
    </div>
  );
}

function PlaceReviewBlock({ place }: { place: AtlasPlaceView }) {
  const reviewMemberships = place.memberships.filter(
    (membership) => membership.listKind === "REVIEW",
  );
  if (reviewMemberships.length === 0) {
    return null;
  }
  return (
    <section
      data-testid="place-review-block"
      aria-label="Moje opinie z Google Maps o tym miejscu"
      className="mt-3 rounded-2xl border border-atlas-accent/25 bg-atlas-accent-soft/60 px-3.5 py-3"
    >
      <p className="flex items-center gap-1.5 text-[11px] font-semibold tracking-wide text-atlas-accent uppercase">
        <Star className="h-3 w-3" aria-hidden="true" />
        Moje opinie z Google Maps o tym miejscu
      </p>
      {reviewMemberships.map((membership) => (
        <blockquote key={membership.listName} className="mt-1.5">
          <Quote className="h-3.5 w-3.5 text-atlas-accent/50" aria-hidden="true" />
          <p
            data-testid="place-review-quote"
            className="mt-1 font-editorial text-[15px] leading-relaxed text-atlas-ink"
          >
            <span aria-hidden="true" className="text-atlas-accent/60">
              “
            </span>
            {membership.note?.trim() || "Ten eksport nie zawiera tekstu opinii."}
            <span aria-hidden="true" className="text-atlas-accent/60">
              ”
            </span>
          </p>
        </blockquote>
      ))}
    </section>
  );
}

function PlaceCategoryPicker({
  place,
  isMutating,
  onUpdateCategory,
}: {
  place: AtlasPlaceView;
  isMutating: boolean;
  onUpdateCategory: (place: AtlasPlaceView, nextCategory: PlaceCategory) => void;
}) {
  return (
    <div className="mt-2 flex items-center gap-2 text-[12px] text-atlas-muted">
      <label htmlFor="place-category-select" className="shrink-0 font-medium">
        Category
      </label>
      <select
        id="place-category-select"
        data-testid="place-category-select"
        aria-label="Place category"
        disabled={isMutating}
        value={place.category}
        onChange={(event) => onUpdateCategory(place, event.target.value as PlaceCategory)}
        className="h-7 min-w-0 flex-1 cursor-pointer rounded-full border border-atlas-border bg-white/80 px-2.5 text-[12px] text-atlas-ink outline-none focus:border-atlas-accent disabled:opacity-50"
      >
        {CATEGORY_OPTIONS.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
      {place.subcategory && <span className="truncate">{place.subcategory}</span>}
      {place.categorySource === "MANUAL" && (
        <span
          data-testid="place-category-manual-badge"
          className="shrink-0 rounded-full bg-atlas-accent-soft px-2 py-0.5 text-[10px] font-medium text-atlas-accent"
        >
          Manual
        </span>
      )}
    </div>
  );
}

function PlaceNoteEditor({
  place,
  isMutating,
  onUpdateNote,
}: {
  place: AtlasPlaceView;
  isMutating: boolean;
  onUpdateNote: (place: AtlasPlaceView, personalNote: string) => void;
}) {
  const [noteDraft, setNoteDraft] = useState(place.personalNote ?? "");
  return (
    <div className="mt-3 border-t border-atlas-border pt-2.5">
      <label htmlFor="place-personal-note" className="text-[12px] font-medium text-atlas-muted">
        Personal note
      </label>
      <textarea
        id="place-personal-note"
        data-testid="place-note-input"
        aria-label="Personal note"
        rows={3}
        maxLength={2000}
        disabled={isMutating}
        value={noteDraft}
        onChange={(event) => setNoteDraft(event.target.value)}
        placeholder="Add a memory, tip, or reminder..."
        className="mt-1 w-full resize-none rounded-xl border border-atlas-border bg-white/80 px-2.5 py-2 text-[13px] text-atlas-ink outline-none focus:border-atlas-accent disabled:opacity-50"
      />
      <div className="mt-1 flex items-center justify-between gap-2">
        <span className="text-[11px] tabular-nums text-atlas-muted">{noteDraft.length}/2000</span>
        <button
          type="button"
          data-testid="place-note-save-button"
          disabled={isMutating || noteDraft.trim() === (place.personalNote ?? "")}
          onClick={() => onUpdateNote(place, noteDraft)}
          className="atlas-pill h-7 bg-white/80 px-2.5 text-[12px]"
        >
          Save note
        </button>
      </div>
    </div>
  );
}

export function PlaceDetailCard({
  place,
  lists,
  isMutating,
  offsetForStats = false,
  onClose,
  onUpdateVisitStatus,
  onUpdateCategory,
  onUpdateNote,
  onUpdateLists,
  onDeletePlace,
}: PlaceDetailCardProps) {
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const safeExternalUrl = place.memberships.find(
    (m) => m.sourceUrl && /^https?:\/\//i.test(m.sourceUrl),
  )?.sourceUrl;
  const isApproxLocation = place.coordSource === "TAKEOUT_S2_APPROX";
  const locationSummary =
    [place.cityName, place.admin1Name, place.countryCode].filter(Boolean).join(" · ") ||
    `${place.lat.toFixed(4)}, ${place.lng.toFixed(4)}`;
  const visitDates = formatVisitDates(place.firstVisitedAt, place.lastVisitedAt);

  return (
    <article
      data-testid="place-detail-card"
      aria-label={place.canonicalName}
      className={`atlas-panel pointer-events-auto fixed bottom-4 left-4 z-20 max-h-[calc(100dvh-var(--atlas-header-offset)-2rem)] w-88 max-w-[calc(100vw-2rem)] overflow-x-hidden overflow-y-auto transition-[left] motion-reduce:transition-none ${
        offsetForStats ? "md:left-(--atlas-stats-offset)" : ""
      }`}
    >
      <PlacePhotoBanner place={place} />

      <div className="p-4">
        <PlaceCardHeader
          place={place}
          isApproxLocation={isApproxLocation}
          locationSummary={locationSummary}
          onClose={onClose}
        />

        <p className="mt-2 text-[13px] font-medium tabular-nums text-atlas-ink">
          <span data-testid="place-visit-status" className="text-atlas-accent">
            {visitStatusLabel(place.visitStatus)}
            {place.visitStatus === "VISITED" && place.visitSource && (
              <>
                {" · "}
                <span data-testid="place-visit-source">{visitSourceLabel(place.visitSource)}</span>
              </>
            )}
          </span>
          {" · "}
          <span className="text-atlas-muted">{derivedRoleLabel(place.derivedRole)}</span>
          {place.visitCount > 0 && (
            <span className="text-atlas-muted">
              {" · "}
              {place.visitCount} visit{place.visitCount === 1 ? "" : "s"}
            </span>
          )}
        </p>

        <PlaceReviewBlock place={place} />

        <PlaceCategoryPicker
          place={place}
          isMutating={isMutating}
          onUpdateCategory={onUpdateCategory}
        />

        {visitDates && (
          <p
            data-testid="place-visit-dates"
            className="mt-1 text-[12px] tabular-nums text-atlas-muted"
          >
            {visitDates}
          </p>
        )}

        <PlaceNoteEditor
          key={place.personalNote ?? ""}
          place={place}
          isMutating={isMutating}
          onUpdateNote={onUpdateNote}
        />

        <PlaceListEditor
          place={place}
          lists={lists}
          isMutating={isMutating}
          onUpdateLists={onUpdateLists}
        />

        <PlaceCardFooter
          place={place}
          isMutating={isMutating}
          safeExternalUrl={safeExternalUrl}
          confirmingDelete={confirmingDelete}
          onUpdateVisitStatus={onUpdateVisitStatus}
          onToggleDeleteConfirm={() => setConfirmingDelete((previous) => !previous)}
          onDeletePlace={onDeletePlace}
        />
      </div>
    </article>
  );
}
