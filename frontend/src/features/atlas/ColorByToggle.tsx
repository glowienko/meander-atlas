import type { AtlasColorBy } from "./viewState";

const OPTIONS: readonly { value: AtlasColorBy; label: string }[] = [
  { value: "status", label: "Status" },
  { value: "list", label: "List" },
  { value: "category", label: "Category" },
];

const OPTION_HINTS: Readonly<Record<AtlasColorBy, string>> = {
  status: "Color pins by visit state — display only, filtering stays in Status",
  list: "Color pins by their saved list — display only",
  category: "Color pins by place category — display only",
};

interface ColorByToggleProps {
  value: AtlasColorBy;
  onChange: (value: AtlasColorBy) => void;
}

export function ColorByToggle({ value, onChange }: ColorByToggleProps) {
  return (
    <fieldset
      data-testid="color-by-toggle"
      aria-label="Color pins by"
      title="Color pins by visit status, saved list, or category — display only"
      className="flex items-center gap-0.5 rounded-full border border-atlas-border bg-white/75 px-1 py-0.5"
    >
      <span className="pl-1 text-[11px] font-medium tracking-wide text-atlas-muted uppercase">
        Color pins by
      </span>
      {OPTIONS.map((option) => (
        <button
          key={option.value}
          type="button"
          data-testid={`color-by-${option.value}`}
          title={OPTION_HINTS[option.value]}
          aria-pressed={value === option.value}
          onClick={() => onChange(option.value)}
          className="cursor-pointer rounded-full px-1.5 py-0.5 text-[12px] font-medium text-atlas-muted aria-pressed:bg-atlas-accent-soft aria-pressed:text-atlas-accent"
        >
          {option.label}
        </button>
      ))}
    </fieldset>
  );
}
