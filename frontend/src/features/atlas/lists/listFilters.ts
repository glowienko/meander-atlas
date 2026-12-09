import type { ListFacetView } from "../../../api/client";
import { resolveListColor } from "../map/atlasPalette";

interface ListFilterOption {
  value: string;
  label: string;
  count: number;
  color: string;
}

export function visibleListFacets(facets: readonly ListFacetView[]): readonly ListFacetView[] {
  return facets.filter((facet) => !facet.hidden);
}

export function filterableListFacets(facets: readonly ListFacetView[]): readonly ListFacetView[] {
  return visibleListFacets(facets).filter((facet) => facet.placeCount > 0);
}

export function listFilterOptions(facets: readonly ListFacetView[]): readonly ListFilterOption[] {
  return [...filterableListFacets(facets)]
    .sort((left, right) => left.listName.localeCompare(right.listName))
    .map((facet) => ({
      value: facet.listName,
      label: facet.listName,
      count: facet.placeCount,
      color: resolveListColor(facet.listName, facet.colorHex),
    }));
}
