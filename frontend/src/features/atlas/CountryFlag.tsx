import { countryName, normalizeCountryCode } from "./countryFlags";

interface CountryFlagProps {
  code?: string | null;
  label?: string;
  decorative?: boolean;
  className?: string;
}

export function CountryFlag({ code, label, decorative = false, className = "" }: CountryFlagProps) {
  const normalized = normalizeCountryCode(code);
  const accessibleLabel = label ?? countryName(normalized) ?? normalized ?? "Unknown country";
  const accessibility = decorative
    ? { "aria-hidden": true as const }
    : { role: "img" as const, "aria-label": `Flag of ${accessibleLabel}` };
  const testId = decorative
    ? undefined
    : normalized
      ? `country-flag-${normalized}`
      : "country-flag-fallback";
  return (
    <span
      data-testid={testId}
      title={decorative ? undefined : accessibleLabel}
      {...accessibility}
      className={`fi ${normalized ? `fi-${normalized.toLowerCase()}` : "fi-xx"} inline-block shrink-0 rounded-[2px] align-middle ring-1 ring-black/10 ${className}`}
    />
  );
}
