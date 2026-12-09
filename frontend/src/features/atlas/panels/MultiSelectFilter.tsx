import { ChevronDown } from "lucide-react";
import { useRef, useState } from "react";
import { usePopoverDismiss } from "../state/usePopoverDismiss";

export interface MultiSelectOption {
  value: string;
  label: string;
  count?: number;
  color?: string;
}

interface MultiSelectFilterProps {
  testId: string;
  ariaLabel: string;
  emptyLabel: string;
  hint?: string;
  options: readonly MultiSelectOption[];
  selected: readonly string[];
  onChange: (values: string[]) => void;
}

const TRIGGER_CLASS =
  "flex h-8 cursor-pointer items-center gap-1 rounded-full border border-atlas-border bg-white/75 px-2.5 text-[13px] text-atlas-ink outline-none hover:bg-white focus:border-atlas-accent";

export function MultiSelectFilter({
  testId,
  ariaLabel,
  emptyLabel,
  hint,
  options,
  selected,
  onChange,
}: MultiSelectFilterProps) {
  const [open, setOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement | null>(null);

  usePopoverDismiss(open, containerRef, setOpen);

  const toggleValue = (value: string) => {
    onChange(
      selected.includes(value) ? selected.filter((item) => item !== value) : [...selected, value],
    );
  };

  const selectedLabels = selected.map(
    (value) => options.find((option) => option.value === value)?.label ?? value,
  );
  const firstLabel = selectedLabels[0] ?? "";
  const summary =
    selectedLabels.length === 0
      ? emptyLabel
      : selectedLabels.length === 1
        ? firstLabel
        : `${firstLabel} +${selectedLabels.length - 1}`;
  const fullSelection = selectedLabels.join(", ");

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        data-testid={testId}
        aria-label={selected.length === 0 ? ariaLabel : `${ariaLabel}: ${fullSelection}`}
        aria-expanded={open}
        title={selected.length === 0 ? (hint ?? emptyLabel) : fullSelection}
        onClick={() => setOpen((previous) => !previous)}
        className={TRIGGER_CLASS}
      >
        <span className="max-w-40 truncate">{summary}</span>
        <ChevronDown className="h-3.5 w-3.5 shrink-0 text-atlas-muted" aria-hidden="true" />
      </button>

      {open && (
        <fieldset
          aria-label={`${ariaLabel} options`}
          data-testid={`${testId}-popover`}
          className="absolute top-9 left-0 z-20 w-60 rounded-2xl border border-atlas-border bg-atlas-surface p-2 text-[13px] shadow-lg"
        >
          <ul className="max-h-72 overflow-y-auto">
            {options.map((option) => (
              <li key={option.value}>
                <label
                  data-testid={`${testId}-option-${option.value}`}
                  className="flex cursor-pointer items-center gap-2 rounded-lg px-1.5 py-1.5 hover:bg-white/75"
                >
                  <input
                    type="checkbox"
                    checked={selected.includes(option.value)}
                    onChange={() => toggleValue(option.value)}
                    className="h-3.5 w-3.5 accent-atlas-accent"
                  />
                  {option.color && (
                    <span
                      aria-hidden="true"
                      className="h-2.5 w-2.5 shrink-0 rounded-full"
                      style={{ backgroundColor: option.color }}
                    />
                  )}
                  <span className="flex-1">{option.label}</span>
                  {typeof option.count === "number" && (
                    <span className="tabular-nums text-atlas-muted">{option.count}</span>
                  )}
                </label>
              </li>
            ))}
          </ul>
          <div className="mt-1 flex justify-end border-t border-atlas-border pt-1.5">
            <button
              type="button"
              data-testid={`${testId}-clear`}
              onClick={() => onChange([])}
              className="rounded px-1.5 py-0.5 text-[12px] font-medium text-atlas-accent hover:bg-white/75"
            >
              Clear
            </button>
          </div>
        </fieldset>
      )}
    </div>
  );
}
