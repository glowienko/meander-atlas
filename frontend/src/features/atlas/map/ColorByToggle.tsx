import { SegmentedToggle, type SegmentedToggleOption } from "../panels/SegmentedToggle";
import type { AtlasColorBy } from "../state/viewState";

const OPTIONS: readonly SegmentedToggleOption<AtlasColorBy>[] = [
  {
    value: "status",
    label: "Status",
    testId: "color-by-status",
    title: "Color pins by visit state — display only, filtering stays in Status",
  },
  {
    value: "list",
    label: "List",
    testId: "color-by-list",
    title: "Color pins by their saved list — display only",
  },
  {
    value: "category",
    label: "Category",
    testId: "color-by-category",
    title: "Color pins by place category — display only",
  },
];

const COLOR_BY_BUTTON_CLASS =
  "cursor-pointer rounded-full px-1.5 py-0.5 text-[12px] font-medium text-atlas-muted aria-pressed:bg-atlas-accent-soft aria-pressed:text-atlas-accent";

interface ColorByToggleProps {
  value: AtlasColorBy;
  onChange: (value: AtlasColorBy) => void;
}

export function ColorByToggle({ value, onChange }: ColorByToggleProps) {
  return (
    <SegmentedToggle
      ariaLabel="Color pins by"
      value={value}
      options={OPTIONS}
      onChange={onChange}
      testId="color-by-toggle"
      title="Color pins by visit status, saved list, or category — display only"
      leading={
        <span className="pl-1 text-[11px] font-medium tracking-wide text-atlas-muted uppercase">
          Color pins by
        </span>
      }
      className="flex items-center gap-0.5 rounded-full border border-atlas-border bg-white/75 px-1 py-0.5"
      buttonClassName={() => COLOR_BY_BUTTON_CLASS}
    />
  );
}
