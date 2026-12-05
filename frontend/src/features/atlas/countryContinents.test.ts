import { describe, expect, it } from "vitest";
import {
  continentOfCountry,
  countVisitedInhabitedContinents,
  groupCountriesByContinent,
} from "./countryContinents";

describe("countryContinents", () => {
  it("maps ISO2 country codes to their continents and falls back to Other", () => {
    expect(continentOfCountry("PL")).toBe("Europe");
    expect(continentOfCountry("es")).toBe("Europe");
    expect(continentOfCountry("IR")).toBe("Asia");
    expect(continentOfCountry("JP")).toBe("Asia");
    expect(continentOfCountry("US")).toBe("North America");
    expect(continentOfCountry("BR")).toBe("South America");
    expect(continentOfCountry("MA")).toBe("Africa");
    expect(continentOfCountry("AU")).toBe("Oceania");
    expect(continentOfCountry("AQ")).toBe("Antarctica");
    expect(continentOfCountry("ZZ")).toBe("Other");
  });

  it("groups countries by continent ordered by visited count then total saved count", () => {
    const groups = groupCountriesByContinent([
      { countryCode: "JP", countryName: "Japan", totalPlaces: 10, visitedPlaces: 0 },
      { countryCode: "PL", countryName: "Poland", totalPlaces: 20, visitedPlaces: 15 },
      { countryCode: "ES", countryName: "Spain", totalPlaces: 12, visitedPlaces: 4 },
      { countryCode: "IR", countryName: "Iran", totalPlaces: 5, visitedPlaces: 3 },
      { countryCode: "AQ", countryName: "Antarctica", totalPlaces: 1, visitedPlaces: 1 },
    ]);

    expect(groups.map((group) => group.continent)).toEqual(["Europe", "Asia", "Antarctica"]);
    expect(groups[0]).toMatchObject({
      continent: "Europe",
      visitedCountries: 2,
      totalCountries: 2,
      visitedPlaces: 19,
      totalPlaces: 32,
    });
    expect(groups[1]).toMatchObject({
      continent: "Asia",
      visitedCountries: 1,
      totalCountries: 2,
    });
    expect(countVisitedInhabitedContinents(groups)).toBe(2);
  });
});
