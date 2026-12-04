import { Palette, X } from "lucide-react";
import { useRef, useState } from "react";
import type { AccountListFacetView, ListPreferenceRequest } from "../../api/client";
import { fallbackListColor, LIST_COLORS } from "./atlasPalette";
import { usePopoverDismiss } from "./usePopoverDismiss";

interface ListPreferencesPanelProps {
  accountLists: readonly AccountListFacetView[];
  isSaving: boolean;
  onUpdate: (request: ListPreferenceRequest) => void;
}

const TRIGGER_CLASS =
  "flex h-8 cursor-pointer items-center gap-1 rounded-full border border-atlas-border bg-white/75 px-2.5 text-[13px] text-atlas-ink outline-none hover:bg-white focus:border-atlas-accent";

function preferenceRowId(facet: AccountListFacetView): string {
  return `${facet.accountLabel}-${facet.listName}`;
}

export function ListPreferencesPanel({
  accountLists,
  isSaving,
  onUpdate,
}: ListPreferencesPanelProps) {
  const [open, setOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement | null>(null);

  usePopoverDismiss(open, containerRef, setOpen);

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        data-testid="list-preferences-button"
        aria-label="List colors and visibility"
        aria-expanded={open}
        onClick={() => setOpen((previous) => !previous)}
        className={TRIGGER_CLASS}
      >
        <Palette className="h-3.5 w-3.5 text-atlas-muted" aria-hidden="true" />
        Lists
      </button>

      {open && (
        <section
          data-testid="list-preferences-panel"
          aria-label="List preferences"
          className="absolute top-9 right-0 z-20 w-72 rounded-2xl border border-atlas-border bg-atlas-surface p-2 text-[13px] shadow-lg"
        >
          <div className="flex items-center justify-between gap-2 px-1 pb-1.5">
            <h3 className="font-editorial text-sm font-semibold">List colors</h3>
            <button
              type="button"
              aria-label="Close list preferences"
              onClick={() => setOpen(false)}
              className="atlas-icon-button p-0.5"
            >
              <X className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
          </div>

          {accountLists.length === 0 ? (
            <p className="px-1 py-2 text-atlas-muted">No saved lists yet.</p>
          ) : (
            <ul className="max-h-80 overflow-y-auto">
              {accountLists.map((facet) => {
                const rowId = preferenceRowId(facet);
                const currentColor =
                  facet.colorHex ?? fallbackListColor(facet.accountLabel, facet.listName);
                const request: ListPreferenceRequest = {
                  accountLabel: facet.accountLabel,
                  listName: facet.listName,
                  colorHex: facet.colorHex,
                  hidden: facet.hidden,
                };
                return (
                  <li
                    key={rowId}
                    data-testid={`preference-row-${rowId}`}
                    className="rounded-lg px-1 py-1.5 hover:bg-white/75"
                  >
                    <div className="flex items-center gap-2">
                      <span
                        className="h-3 w-3 shrink-0 rounded-full border border-atlas-border"
                        style={{ backgroundColor: currentColor }}
                        aria-hidden="true"
                      />
                      <span className="flex-1 truncate">{facet.listName}</span>
                      <button
                        type="button"
                        data-testid={`preference-reset-${rowId}`}
                        disabled={isSaving || !facet.colorHex}
                        onClick={() => onUpdate({ ...request, colorHex: "" })}
                        className="rounded px-1 text-[11px] font-medium text-atlas-accent disabled:opacity-40"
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
                          onChange={(event) =>
                            onUpdate({ ...request, hidden: event.target.checked })
                          }
                          className="h-3.5 w-3.5 accent-atlas-accent"
                        />
                        Hide
                      </label>
                    </div>
                    <div className="mt-1 flex flex-wrap gap-1 pl-5">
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
                  </li>
                );
              })}
            </ul>
          )}
        </section>
      )}
    </div>
  );
}
