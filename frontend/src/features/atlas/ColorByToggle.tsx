import type { AtlasColorBy } from "./viewState";

const OPTIONS: readonly { value: AtlasColorBy; label: string }[] = [
  { value: "status", label: "Status" },
  { value: "list", label: "List" },
  { value: "category", label: "Category" },
];

interface ColorByToggleProps {
  value: AtlasColorBy;
  onChange: (value: AtlasColorBy) => void;
}

export function ColorByToggle({ value, onChange }: ColorByToggleProps) {
  return (
    <fieldset
      data-testid="color-by-toggle"
      aria-label="Color by"
      className="flex items-center gap-0.5 rounded-full border border-atlas-border bg-white/75 px-1 py-0.5"
    >
      <span className="pl-1.5 text-[11px] font-medium tracking-wide text-atlas-muted uppercase">
        Color
      </span>
      {OPTIONS.map((option) => (
        <button
          key={option.value}
          type="button"
          data-testid={`color-by-${option.value}`}
          aria-pressed={value === option.value}
          onClick={() => onChange(option.value)}
          className="cursor-pointer rounded-full px-2 py-0.5 text-[12px] font-medium text-atlas-muted aria-pressed:bg-atlas-accent-soft aria-pressed:text-atlas-accent"
        >
          {option.label}
        </button>
      ))}
    </fieldset>
  );
}
