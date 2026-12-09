import countries from "flag-icons/country.json";

const COUNTRY_FLAGS: ReadonlyMap<string, { readonly code: string; readonly name: string }> =
  new Map(
    countries.map((country) => [
      country.code.toUpperCase(),
      { code: country.code.toUpperCase(), name: country.name },
    ]),
  );

export function normalizeCountryCode(raw: string | null | undefined): string | null {
  const candidate = raw?.trim().toUpperCase() ?? "";
  return COUNTRY_FLAGS.has(candidate) ? candidate : null;
}

export function countryName(raw: string | null | undefined): string | null {
  const code = normalizeCountryCode(raw);
  return code ? (COUNTRY_FLAGS.get(code)?.name ?? null) : null;
}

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
