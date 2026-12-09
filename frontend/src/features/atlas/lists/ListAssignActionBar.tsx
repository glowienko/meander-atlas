import { FolderPlus } from "lucide-react";
import { useState } from "react";
import type { BulkAssignListRequest, ListAssignMode, ListFacetView } from "../../../api/client";
import { SegmentedToggle, type SegmentedToggleOption } from "../panels/SegmentedToggle";
import { ListTargetNewNameInput, ListTargetPicker, useListTargetPicker } from "./ListTargetPicker";

interface ListAssignActionBarProps {
  selectedPlaceIds: string[];
  lists: readonly ListFacetView[];
  defaultSourceList?: string;
  isSubmitting: boolean;
  onAssign: (request: BulkAssignListRequest) => void;
}

const MODE_OPTIONS: readonly SegmentedToggleOption<ListAssignMode>[] = [
  { value: "ADD", label: "Add", testId: "bulk-list-mode-add" },
  { value: "MOVE", label: "Move", testId: "bulk-list-mode-move" },
];

export function ListAssignActionBar({
  selectedPlaceIds,
  lists,
  defaultSourceList,
  isSubmitting,
  onAssign,
}: ListAssignActionBarProps) {
  const picker = useListTargetPicker(lists, "+ Create new list...");
  const [mode, setMode] = useState<ListAssignMode>("ADD");
  const canSubmit =
    !isSubmitting && selectedPlaceIds.length > 0 && picker.target.listName.length > 0;

  const handleApply = () => {
    if (!canSubmit) {
      return;
    }
    onAssign({
      placeIds: selectedPlaceIds,
      targetListName: picker.target.listName,
      listKind: picker.target.listKind,
      mode,
      sourceListName:
        mode === "MOVE" && defaultSourceList && defaultSourceList.length > 0
          ? defaultSourceList
          : undefined,
    });
  };

  return (
    <div data-testid="bulk-list-action-bar" className="space-y-2 text-[12px]">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="inline-flex items-center gap-1.5 font-semibold text-atlas-ink">
          <FolderPlus className="h-3.5 w-3.5 text-atlas-accent" aria-hidden="true" />
          Organize in list
        </span>
        <SegmentedToggle
          ariaLabel="List assignment mode"
          value={mode}
          options={MODE_OPTIONS}
          onChange={setMode}
          className="inline-flex rounded-full border border-atlas-border bg-white/80 p-0.5"
          buttonClassName={(pressed) =>
            `rounded-full px-2.5 py-0.5 font-medium transition-colors ${
              pressed ? "bg-atlas-accent text-white" : "text-atlas-muted hover:text-atlas-ink"
            }`
          }
        />
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <ListTargetPicker
          picker={picker}
          disabled={isSubmitting}
          createLabel="+ Create new list..."
          showCounts={true}
          testId="bulk-list-select"
          ariaLabel="Target list"
          className="h-8 min-w-36 flex-1 cursor-pointer rounded-full border border-atlas-border bg-white/90 px-3 text-[12px] text-atlas-ink outline-none focus:border-atlas-accent"
        />

        {picker.creatingNew && (
          <ListTargetNewNameInput
            picker={picker}
            disabled={isSubmitting}
            testId="bulk-list-new-name"
            ariaLabel="New list name"
            placeholder="New list name..."
            className="h-8 min-w-36 flex-1 rounded-full border border-atlas-border bg-white/90 px-3 text-[12px] text-atlas-ink outline-none focus:border-atlas-accent"
          />
        )}

        <button
          type="button"
          data-testid="bulk-list-apply-button"
          disabled={!canSubmit}
          onClick={handleApply}
          className="atlas-pill bg-white/90 px-3 py-1 font-medium text-atlas-ink"
        >
          {mode === "MOVE" ? "Move to list" : "Add to list"}
        </button>
      </div>
    </div>
  );
}
