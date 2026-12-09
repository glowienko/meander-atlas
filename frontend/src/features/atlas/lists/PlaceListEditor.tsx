import { X } from "lucide-react";
import type { AtlasPlaceView, ListFacetView, PlaceListEntryRequest } from "../../../api/client";
import { ListTargetNewNameInput, ListTargetPicker, useListTargetPicker } from "./ListTargetPicker";

interface PlaceListEditorProps {
  place: AtlasPlaceView;
  lists: readonly ListFacetView[];
  isMutating: boolean;
  onUpdateLists: (place: AtlasPlaceView, lists: PlaceListEntryRequest[]) => void;
}

function toEntry(membership: AtlasPlaceView["memberships"][number]): PlaceListEntryRequest {
  return {
    listName: membership.listName,
    listKind: membership.listKind,
  };
}

export function PlaceListEditor({ place, lists, isMutating, onUpdateLists }: PlaceListEditorProps) {
  const picker = useListTargetPicker(lists, "+ New list...");
  const canApply = !isMutating && picker.target.listName.length > 0;
  const currentEditable = place.memberships.filter((m) => m.listKind !== "REVIEW");

  const applyTarget = (replaceAll: boolean) => {
    if (!canApply) {
      return;
    }
    const nextLists = replaceAll
      ? [picker.target]
      : [...currentEditable.map(toEntry), picker.target];
    onUpdateLists(place, nextLists);
    if (picker.creatingNew) {
      picker.resetNewName();
    }
  };

  const handleRemove = (listName: string) => {
    const remaining = currentEditable.filter((m) => m.listName !== listName).map(toEntry);
    onUpdateLists(place, remaining);
  };

  return (
    <div className="mt-3 border-t border-atlas-border pt-2.5">
      {currentEditable.length > 0 && (
        <ul className="divide-y divide-atlas-border">
          {currentEditable.map((m) => (
            <li key={m.listName} className="flex items-start justify-between gap-2 py-1.5 text-sm">
              <div className="min-w-0">
                <div className="truncate font-medium">{m.listName}</div>
                {m.note && (
                  <div className="mt-0.5 text-[13px] italic text-atlas-muted">{m.note}</div>
                )}
              </div>
              <button
                type="button"
                data-testid="remove-place-list-button"
                aria-label={`Remove from ${m.listName}`}
                disabled={isMutating}
                onClick={() => handleRemove(m.listName)}
                className="atlas-icon-button h-6 w-6 shrink-0"
              >
                <X className="h-3 w-3" aria-hidden="true" />
              </button>
            </li>
          ))}
        </ul>
      )}

      <div className="mt-2 space-y-1.5 text-[12px]">
        <div className="flex items-center gap-1.5">
          <ListTargetPicker
            picker={picker}
            disabled={isMutating}
            createLabel="+ New list..."
            testId="place-list-select"
            ariaLabel="Choose list for place"
            className="h-7 min-w-0 flex-1 cursor-pointer rounded-full border border-atlas-border bg-white/80 px-2.5 text-[12px] text-atlas-ink outline-none focus:border-atlas-accent"
          />
          <button
            type="button"
            data-testid="place-list-add-button"
            disabled={!canApply}
            onClick={() => applyTarget(false)}
            className="atlas-pill h-7 bg-white/80 px-2.5 text-[12px]"
          >
            Add
          </button>
          <button
            type="button"
            data-testid="place-list-move-button"
            disabled={!canApply}
            onClick={() => applyTarget(true)}
            className="atlas-pill h-7 bg-white/80 px-2.5 text-[12px]"
          >
            Move
          </button>
        </div>

        {picker.creatingNew && (
          <ListTargetNewNameInput
            picker={picker}
            disabled={isMutating}
            testId="place-list-new-name"
            ariaLabel="New list name for place"
            placeholder="New list name..."
            className="h-7 w-full rounded-full border border-atlas-border bg-white/80 px-2.5 text-[12px] text-atlas-ink outline-none focus:border-atlas-accent"
          />
        )}
      </div>
    </div>
  );
}
