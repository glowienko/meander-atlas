import type { AccountListFacetView } from "../../api/client";
import { resolveListColor } from "./atlasPalette";

interface ListFilterOption {
  value: string;
  label: string;
  count: number;
  color: string;
}

export function visibleListFacets(
  facets: readonly AccountListFacetView[],
): readonly AccountListFacetView[] {
  return facets.filter((facet) => !facet.hidden);
}

export function listFilterOptions(
  facets: readonly AccountListFacetView[],
): readonly ListFilterOption[] {
  const uniqueByName = new Map<string, AccountListFacetView>();
  for (const facet of visibleListFacets(facets)) {
    const current = uniqueByName.get(facet.listName);
    uniqueByName.set(
      facet.listName,
      current === undefined
        ? facet
        : {
            ...(facet.placeCount > current.placeCount ? facet : current),
            colorHex: current.colorHex ?? facet.colorHex,
          },
    );
  }
  return [...uniqueByName.values()]
    .sort((left, right) => left.listName.localeCompare(right.listName))
    .map((facet) => ({
      value: facet.listName,
      label: facet.listName,
      count: facet.placeCount,
      color: resolveListColor(facet.accountLabel, facet.listName, facet.colorHex),
    }));
}
