import type { AtlasStatsView } from "../../api/client";

export type ContinentName =
  | "Europe"
  | "Asia"
  | "North America"
  | "South America"
  | "Africa"
  | "Oceania"
  | "Antarctica"
  | "Other";

export type CountryStat = AtlasStatsView["countries"][number];

export interface ContinentGroup {
  continent: ContinentName;
  countries: readonly CountryStat[];
  visitedCountries: number;
  totalCountries: number;
  visitedPlaces: number;
  totalPlaces: number;
}

const CONTINENT_CODES: Readonly<Record<Exclude<ContinentName, "Other">, readonly string[]>> = {
  Europe: [
    "AD",
    "AL",
    "AT",
    "AX",
    "BA",
    "BE",
    "BG",
    "BY",
    "CH",
    "CY",
    "CZ",
    "DE",
    "DK",
    "EE",
    "ES",
    "FI",
    "FO",
    "FR",
    "GB",
    "GG",
    "GI",
    "GR",
    "HR",
    "HU",
    "IE",
    "IM",
    "IS",
    "IT",
    "JE",
    "LI",
    "LT",
    "LU",
    "LV",
    "MC",
    "MD",
    "ME",
    "MK",
    "MT",
    "NL",
    "NO",
    "PL",
    "PT",
    "RO",
    "RS",
    "RU",
    "SE",
    "SI",
    "SJ",
    "SK",
    "SM",
    "UA",
    "VA",
    "XK",
  ],
  Asia: [
    "AE",
    "AF",
    "AM",
    "AZ",
    "BD",
    "BH",
    "BN",
    "BT",
    "CC",
    "CN",
    "CX",
    "GE",
    "HK",
    "ID",
    "IL",
    "IN",
    "IO",
    "IQ",
    "IR",
    "JO",
    "JP",
    "KG",
    "KH",
    "KP",
    "KR",
    "KW",
    "KZ",
    "LA",
    "LB",
    "LK",
    "MM",
    "MN",
    "MO",
    "MV",
    "MY",
    "NP",
    "OM",
    "PH",
    "PK",
    "PS",
    "QA",
    "SA",
    "SG",
    "SY",
    "TH",
    "TJ",
    "TL",
    "TM",
    "TR",
    "TW",
    "UZ",
    "VN",
    "YE",
  ],
  "North America": [
    "AG",
    "AI",
    "AW",
    "BB",
    "BL",
    "BM",
    "BQ",
    "BS",
    "BZ",
    "CA",
    "CR",
    "CU",
    "CW",
    "DM",
    "DO",
    "GD",
    "GL",
    "GP",
    "GT",
    "HN",
    "HT",
    "JM",
    "KN",
    "KY",
    "LC",
    "MF",
    "MQ",
    "MS",
    "MX",
    "NI",
    "PA",
    "PM",
    "PR",
    "SV",
    "SX",
    "TC",
    "TT",
    "US",
    "VC",
    "VG",
    "VI",
  ],
  "South America": [
    "AR",
    "BO",
    "BR",
    "CL",
    "CO",
    "EC",
    "FK",
    "GF",
    "GY",
    "PE",
    "PY",
    "SR",
    "UY",
    "VE",
  ],
  Africa: [
    "AO",
    "BF",
    "BI",
    "BJ",
    "BW",
    "CD",
    "CF",
    "CG",
    "CI",
    "CM",
    "CV",
    "DJ",
    "DZ",
    "EG",
    "EH",
    "ER",
    "ET",
    "GA",
    "GH",
    "GM",
    "GN",
    "GQ",
    "GW",
    "KE",
    "KM",
    "LR",
    "LS",
    "LY",
    "MA",
    "MG",
    "ML",
    "MR",
    "MU",
    "MW",
    "MZ",
    "NA",
    "NE",
    "NG",
    "RE",
    "RW",
    "SC",
    "SD",
    "SH",
    "SL",
    "SN",
    "SO",
    "SS",
    "ST",
    "SZ",
    "TD",
    "TG",
    "TN",
    "TZ",
    "UG",
    "YT",
    "ZA",
    "ZM",
    "ZW",
  ],
  Oceania: [
    "AS",
    "AU",
    "CK",
    "FJ",
    "FM",
    "GU",
    "KI",
    "MH",
    "MP",
    "NC",
    "NF",
    "NR",
    "NU",
    "NZ",
    "PF",
    "PG",
    "PN",
    "PW",
    "SB",
    "TK",
    "TO",
    "TV",
    "UM",
    "VU",
    "WF",
    "WS",
  ],
  Antarctica: ["AQ", "BV", "GS", "HM", "TF"],
};

const CONTINENT_BY_CODE = new Map<string, ContinentName>(
  (
    Object.entries(CONTINENT_CODES) as [Exclude<ContinentName, "Other">, readonly string[]][]
  ).flatMap(([continent, codes]) => codes.map((code) => [code, continent] as const)),
);

const CONTINENT_ORDER: readonly ContinentName[] = [
  "Europe",
  "Asia",
  "North America",
  "South America",
  "Africa",
  "Oceania",
  "Antarctica",
  "Other",
];

export const INHABITED_CONTINENT_COUNT = 6;

export function continentOfCountry(countryCode: string): ContinentName {
  return CONTINENT_BY_CODE.get(countryCode.trim().toUpperCase()) ?? "Other";
}

export function groupCountriesByContinent(countries: readonly CountryStat[]): ContinentGroup[] {
  const buckets = new Map<ContinentName, CountryStat[]>();
  for (const country of countries) {
    const continent = continentOfCountry(country.countryCode);
    const list = buckets.get(continent);
    if (list) {
      list.push(country);
    } else {
      buckets.set(continent, [country]);
    }
  }
  return [...buckets.entries()]
    .map(([continent, entries]) => ({
      continent,
      countries: entries,
      visitedCountries: entries.filter((c) => c.visitedPlaces > 0).length,
      totalCountries: entries.length,
      visitedPlaces: entries.reduce((sum, c) => sum + c.visitedPlaces, 0),
      totalPlaces: entries.reduce((sum, c) => sum + c.totalPlaces, 0),
    }))
    .sort((a, b) => {
      if (b.visitedCountries !== a.visitedCountries) {
        return b.visitedCountries - a.visitedCountries;
      }
      if (b.totalCountries !== a.totalCountries) {
        return b.totalCountries - a.totalCountries;
      }
      return CONTINENT_ORDER.indexOf(a.continent) - CONTINENT_ORDER.indexOf(b.continent);
    });
}

export function countVisitedInhabitedContinents(groups: readonly ContinentGroup[]): number {
  return groups.filter(
    (group) =>
      group.visitedCountries > 0 && group.continent !== "Antarctica" && group.continent !== "Other",
  ).length;
}
