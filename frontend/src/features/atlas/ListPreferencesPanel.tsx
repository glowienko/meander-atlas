import { ArrowRightLeft, Palette, Trash2, X } from "lucide-react";
import { useRef, useState } from "react";
import type {
  DeleteListRequest,
  ListFacetView,
  ListPreferenceRequest,
  MergeListRequest,
} from "../../api/client";
import { fallbackListColor, LIST_COLORS } from "./atlasPalette";
import { usePopoverDismiss } from "./usePopoverDismiss";

interface ListPreferencesPanelProps {
  lists: readonly ListFacetView[];
  isSaving: boolean;
  onUpdate: (request: ListPreferenceRequest) => void;
  onMergeList?: (request: MergeListRequest) => void;
  onDeleteList?: (request: DeleteListRequest) => void;
}

type RowAction = { kind: "merge"; listName: string } | { kind: "delete"; listName: string } | null;

const TRIGGER_CLASS =
  "flex h-7 cursor-pointer items-center gap-1 rounded-full border border-atlas-border bg-white/75 px-2.5 text-[12.5px] text-atlas-ink outline-none hover:bg-white focus:border-atlas-accent";

function ListMergeForm({
  sourceListName,
  otherLists,
  isSaving,
  onSubmit,
  onCancel,
}: {
  sourceListName: string;
  otherLists: readonly ListFacetView[];
  isSaving: boolean;
  onSubmit: (request: MergeListRequest) => void;
  onCancel: () => void;
}) {
  const [selectedTarget, setSelectedTarget] = useState(otherLists[0]?.listName ?? "");
  const [customTarget, setCustomTarget] = useState("");
  const targetListName = (customTarget.trim() || selectedTarget).trim();
  const canSubmit = targetListName.length > 0 && targetListName !== sourceListName && !isSaving;

  return (
    <div
      data-testid={`preference-merge-form-${sourceListName}`}
      className="mt-2 space-y-1.5 rounded-xl border border-atlas-border bg-white/85 p-2 text-[12px]"
    >
      <p className="font-medium text-atlas-ink">Move all places from “{sourceListName}” into:</p>
      {otherLists.length > 0 && (
        <select
          data-testid={`preference-merge-select-${sourceListName}`}
          aria-label={`Target list for ${sourceListName}`}
          value={selectedTarget}
          disabled={isSaving}
          onChange={(event) => {
            setSelectedTarget(event.target.value);
            setCustomTarget("");
          }}
          className="h-7 w-full rounded-lg border border-atlas-border bg-white px-2 text-[12px] text-atlas-ink outline-none focus:border-atlas-accent"
        >
          {otherLists.map((candidate) => (
            <option key={candidate.listName} value={candidate.listName}>
              {candidate.listName} ({candidate.placeCount})
            </option>
          ))}
        </select>
      )}
      <input
        type="text"
        data-testid={`preference-merge-new-${sourceListName}`}
        aria-label={`New target list name for ${sourceListName}`}
        placeholder="Or type a new list name to rename…"
        maxLength={120}
        disabled={isSaving}
        value={customTarget}
        onChange={(event) => setCustomTarget(event.target.value)}
        className="h-7 w-full rounded-lg border border-atlas-border bg-white px-2 text-[12px] text-atlas-ink outline-none focus:border-atlas-accent"
      />
      <div className="flex items-center justify-end gap-1.5">
        <button type="button" onClick={onCancel} className="atlas-pill h-6 px-2 text-[11px]">
          Cancel
        </button>
        <button
          type="button"
          data-testid={`preference-merge-submit-${sourceListName}`}
          disabled={!canSubmit}
          onClick={() => onSubmit({ sourceListName, targetListName })}
          className="atlas-pill-solid h-6 px-2.5 text-[11px]"
        >
          Move & merge
        </button>
      </div>
    </div>
  );
}

function ListDeleteConfirm({
  facet,
  isSaving,
  onDelete,
  onCancel,
}: {
  facet: ListFacetView;
  isSaving: boolean;
  onDelete: (request: DeleteListRequest) => void;
  onCancel: () => void;
}) {
  return (
    <div
      data-testid={`preference-delete-confirm-${facet.listName}`}
      className="mt-2 space-y-1.5 rounded-xl border border-atlas-danger/30 bg-red-50/75 p-2 text-[12px]"
    >
      <p className="font-medium text-atlas-danger">
        Remove “{facet.listName}” ({facet.placeCount} {facet.placeCount === 1 ? "place" : "places"}
        )?
      </p>
      <div className="flex flex-wrap items-center justify-end gap-1.5">
        <button
          type="button"
          disabled={isSaving}
          onClick={onCancel}
          className="atlas-pill h-6 bg-white px-2 text-[11px]"
        >
          Cancel
        </button>
        <button
          type="button"
          data-testid={`preference-delete-only-${facet.listName}`}
          disabled={isSaving}
          onClick={() => onDelete({ listName: facet.listName, mode: "REMOVE_LIST_ONLY" })}
          className="atlas-pill h-6 bg-white px-2 text-[11px]"
        >
          Remove list only
        </button>
        {facet.placeCount > 0 && (
          <button
            type="button"
            data-testid={`preference-delete-places-${facet.listName}`}
            disabled={isSaving}
            onClick={() => onDelete({ listName: facet.listName, mode: "DELETE_PLACES" })}
            className="inline-flex h-6 cursor-pointer items-center rounded-full bg-atlas-danger px-2.5 text-[11px] font-semibold text-white hover:opacity-90 disabled:opacity-50"
          >
            Delete {facet.placeCount} {facet.placeCount === 1 ? "place" : "places"}
          </button>
        )}
      </div>
    </div>
  );
}

function ListPreferenceRow({
  facet,
  otherLists,
  activeAction,
  isSaving,
  onToggleAction,
  onUpdate,
  onMergeList,
  onDeleteList,
}: {
  facet: ListFacetView;
  otherLists: readonly ListFacetView[];
  activeAction: RowAction;
  isSaving: boolean;
  onToggleAction: (next: RowAction) => void;
  onUpdate: (request: ListPreferenceRequest) => void;
  onMergeList?: (request: MergeListRequest) => void;
  onDeleteList?: (request: DeleteListRequest) => void;
}) {
  const rowId = facet.listName;
  const currentColor = facet.colorHex ?? fallbackListColor(facet.listName);
  const request: ListPreferenceRequest = {
    listName: facet.listName,
    colorHex: facet.colorHex,
    hidden: facet.hidden,
  };
  const isMerging = activeAction?.kind === "merge" && activeAction.listName === rowId;
  const isDeleting = activeAction?.kind === "delete" && activeAction.listName === rowId;

  return (
    <li
      data-testid={`preference-row-${rowId}`}
      className="rounded-lg px-1.5 py-1.5 hover:bg-white/75"
    >
      <div className="flex items-center gap-1.5">
        <span
          className="h-3 w-3 shrink-0 rounded-full border border-atlas-border"
          style={{ backgroundColor: currentColor }}
          aria-hidden="true"
        />
        <span className="min-w-0 flex-1 truncate font-medium text-atlas-ink">{facet.listName}</span>
        <span className="shrink-0 text-[11px] tabular-nums text-atlas-muted">
          <span data-testid={`preference-count-${rowId}`}>{facet.placeCount}</span>
        </span>
        <button
          type="button"
          data-testid={`preference-reset-${rowId}`}
          disabled={isSaving || !facet.colorHex}
          onClick={() => onUpdate({ ...request, colorHex: "" })}
          className="cursor-pointer rounded px-1 text-[11px] font-medium text-atlas-accent disabled:cursor-not-allowed disabled:opacity-40"
        >
          Default
        </button>
        <label className="flex cursor-pointer items-center gap-1 text-[11px] text-atlas-muted">
          <input
            type="checkbox"
            data-testid={`preference-hidden-${rowId}`}
            aria-label={`Hide ${facet.listName}`}
            disabled={isSaving}
            checked={facet.hidden}
            onChange={(event) => onUpdate({ ...request, hidden: event.target.checked })}
            className="h-3.5 w-3.5 accent-atlas-accent"
          />
          Hide
        </label>
        {onMergeList && (
          <button
            type="button"
            data-testid={`preference-merge-${rowId}`}
            aria-label={`Merge or rename ${facet.listName}`}
            title="Move into another list or rename"
            disabled={isSaving}
            onClick={() => onToggleAction(isMerging ? null : { kind: "merge", listName: rowId })}
            className={`atlas-icon-button p-0.5 ${isMerging ? "bg-atlas-accent-soft text-atlas-accent" : ""}`}
          >
            <ArrowRightLeft className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        )}
        {onDeleteList && (
          <button
            type="button"
            data-testid={`preference-delete-${rowId}`}
            aria-label={`Delete ${facet.listName}`}
            title="Remove list or delete its places"
            disabled={isSaving}
            onClick={() => onToggleAction(isDeleting ? null : { kind: "delete", listName: rowId })}
            className={`atlas-icon-button p-0.5 hover:bg-red-50 hover:text-atlas-danger ${isDeleting ? "bg-red-50 text-atlas-danger" : ""}`}
          >
            <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        )}
      </div>

      <div className="mt-1 flex flex-wrap gap-1 pl-4.5">
        {LIST_COLORS.map((hex) => (
          <button
            key={hex}
            type="button"
            data-testid={`preference-color-${rowId}-${hex.slice(1)}`}
            aria-label={`Set ${facet.listName} to ${hex}`}
            aria-pressed={(facet.colorHex ?? "").toLowerCase() === hex.toLowerCase()}
            disabled={isSaving}
            onClick={() => onUpdate({ ...request, colorHex: hex })}
            className="h-4 w-4 cursor-pointer rounded-full border border-atlas-border aria-pressed:ring-2 aria-pressed:ring-atlas-accent aria-pressed:ring-offset-1"
            style={{ backgroundColor: hex }}
          />
        ))}
      </div>

      {isMerging && onMergeList && (
        <ListMergeForm
          sourceListName={facet.listName}
          otherLists={otherLists}
          isSaving={isSaving}
          onSubmit={(mergeRequest) => {
            onToggleAction(null);
            onMergeList(mergeRequest);
          }}
          onCancel={() => onToggleAction(null)}
        />
      )}

      {isDeleting && onDeleteList && (
        <ListDeleteConfirm
          facet={facet}
          isSaving={isSaving}
          onDelete={(deleteRequest) => {
            onToggleAction(null);
            onDeleteList(deleteRequest);
          }}
          onCancel={() => onToggleAction(null)}
        />
      )}
    </li>
  );
}

export function ListPreferencesPanel({
  lists,
  isSaving,
  onUpdate,
  onMergeList,
  onDeleteList,
}: ListPreferencesPanelProps) {
  const [open, setOpen] = useState(false);
  const [activeAction, setActiveAction] = useState<RowAction>(null);
  const containerRef = useRef<HTMLDivElement | null>(null);

  const closePanel = () => {
    setOpen(false);
    setActiveAction(null);
  };

  usePopoverDismiss(open, containerRef, (nextOpen) => {
    if (nextOpen) {
      setOpen(true);
    } else {
      closePanel();
    }
  });

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        data-testid="list-preferences-button"
        aria-label="Manage lists, colors, and visibility"
        aria-expanded={open}
        onClick={() => {
          setOpen((previous) => !previous);
          setActiveAction(null);
        }}
        className={TRIGGER_CLASS}
      >
        <Palette className="h-3.5 w-3.5 text-atlas-muted" aria-hidden="true" />
        Lists
      </button>

      {open && (
        <section
          data-testid="list-preferences-panel"
          aria-label="List preferences"
          className="absolute top-8 right-0 z-20 w-80 max-w-[calc(100vw-2rem)] rounded-2xl border border-atlas-border bg-[rgba(250,249,246,0.97)] p-2.5 text-[13px] shadow-xl backdrop-blur-md"
        >
          <div className="flex items-center justify-between gap-2 px-1 pb-1.5">
            <h3 className="font-editorial text-sm font-semibold">Manage lists</h3>
            <button
              type="button"
              aria-label="Close list preferences"
              onClick={closePanel}
              className="atlas-icon-button p-0.5"
            >
              <X className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
          </div>

          {lists.length === 0 ? (
            <p className="px-1 py-2 text-atlas-muted">No saved lists yet.</p>
          ) : (
            <ul className="max-h-96 divide-y divide-atlas-border/50 overflow-y-auto">
              {lists.map((facet) => (
                <ListPreferenceRow
                  key={facet.listName}
                  facet={facet}
                  otherLists={lists.filter((other) => other.listName !== facet.listName)}
                  activeAction={activeAction}
                  isSaving={isSaving}
                  onToggleAction={setActiveAction}
                  onUpdate={onUpdate}
                  onMergeList={onMergeList}
                  onDeleteList={onDeleteList}
                />
              ))}
            </ul>
          )}
        </section>
      )}
    </div>
  );
}
