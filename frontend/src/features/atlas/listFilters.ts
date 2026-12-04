import type { ListFacetView } from "../../api/client";
import { resolveListColor } from "./atlasPalette";

interface ListFilterOption {
  value: string;
  label: string;
  count: number;
  color: string;
}

export function visibleListFacets(facets: readonly ListFacetView[]): readonly ListFacetView[] {
  return facets.filter((facet) => !facet.hidden);
}

export function listFilterOptions(facets: readonly ListFacetView[]): readonly ListFilterOption[] {
  return [...visibleListFacets(facets)]
    .sort((left, right) => left.listName.localeCompare(right.listName))
    .map((facet) => ({
      value: facet.listName,
      label: facet.listName,
      count: facet.placeCount,
      color: resolveListColor(facet.listName, facet.colorHex),
    }));
}
