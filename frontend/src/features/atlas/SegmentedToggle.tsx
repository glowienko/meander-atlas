import type { LucideIcon } from "lucide-react";
import type { ReactNode } from "react";

export interface SegmentedToggleOption<T extends string> {
  value: T;
  label: string;
  Icon?: LucideIcon;
  testId?: string;
  title?: string;
}

interface SegmentedToggleProps<T extends string> {
  ariaLabel: string;
  value: T;
  options: readonly SegmentedToggleOption<T>[];
  onChange: (value: T) => void;
  testId?: string;
  title?: string;
  leading?: ReactNode;
  className?: string;
  buttonClassName: (pressed: boolean) => string;
}

export function SegmentedToggle<T extends string>({
  ariaLabel,
  value,
  options,
  onChange,
  testId,
  title,
  leading,
  className,
  buttonClassName,
}: SegmentedToggleProps<T>) {
  return (
    <fieldset data-testid={testId} title={title} aria-label={ariaLabel} className={className}>
      {leading}
      {options.map(
        ({ value: optionValue, label, Icon, testId: optionTestId, title: optionTitle }) => (
          <button
            key={optionValue}
            type="button"
            data-testid={optionTestId}
            title={optionTitle}
            onClick={() => onChange(optionValue)}
            aria-pressed={value === optionValue}
            className={buttonClassName(value === optionValue)}
          >
            {Icon && <Icon className="h-3.5 w-3.5" aria-hidden="true" />}
            {label}
          </button>
        ),
      )}
    </fieldset>
  );
}
