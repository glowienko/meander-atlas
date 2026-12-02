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
