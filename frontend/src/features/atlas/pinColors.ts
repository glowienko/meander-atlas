import type { AccountListFacetView, AtlasPlaceView, ListKind } from "../../api/client";
import {
  CATEGORY_COLORS,
  FAVORITE_RING,
  fallbackListColor,
  MUST_SEE_RING,
  PAPER,
  STATUS_COLORS,
} from "./atlasPalette";
import type { AtlasColorBy } from "./viewState";

export type ListPreferences = ReadonlyMap<string, AccountListFacetView>;

type PlaceMembership = AtlasPlaceView["memberships"][number];

const LIST_KIND_RANK: Readonly<Record<ListKind, number>> = {
  STARRED: 0,
  FAVORITE: 1,
  WANT_TO_GO: 2,
  CUSTOM: 3,
  REVIEW: 4,
};

interface PinPaint {
  fill: string;
  ring: string;
  strokeWidth: number;
}

export function listKey(accountLabel: string, listName: string): string {
  return `${accountLabel}\u0000${listName}`;
}

export function toListPreferences(facets: readonly AccountListFacetView[]): ListPreferences {
  return new Map(facets.map((facet) => [listKey(facet.accountLabel, facet.listName), facet]));
}

export function orderedListMemberships(
  place: AtlasPlaceView,
  preferences: ListPreferences,
): readonly PlaceMembership[] {
  const isVisible = (membership: PlaceMembership) =>
    preferences.get(listKey(membership.accountLabel, membership.listName))?.hidden !== true;
  const sorted = [...place.memberships]
    .filter(isVisible)
    .sort(
      (left, right) =>
        LIST_KIND_RANK[left.listKind] - LIST_KIND_RANK[right.listKind] ||
        left.listName.localeCompare(right.listName) ||
        left.accountLabel.localeCompare(right.accountLabel),
    );
  return [
    ...new Map(
      sorted.map((membership) => [
        listKey(membership.accountLabel, membership.listName),
        membership,
      ]),
    ).values(),
  ];
}

function listColor(membership: PlaceMembership, preferences: ListPreferences): string {
  const facet = preferences.get(listKey(membership.accountLabel, membership.listName));
  return facet?.colorHex ?? fallbackListColor(membership.accountLabel, membership.listName);
}

function roleRing(derivedRole: AtlasPlaceView["derivedRole"]): { color: string; width: number } {
  switch (derivedRole) {
    case "MUST_SEE":
    case "PREFERRED_HOTEL":
      return { color: MUST_SEE_RING, width: 2.5 };
    case "FAVORITE":
      return { color: FAVORITE_RING, width: 2 };
    default:
      return { color: PAPER, width: 1.5 };
  }
}

export function pinPaint(
  place: AtlasPlaceView,
  colorBy: AtlasColorBy,
  preferences: ListPreferences,
): PinPaint {
  const role = roleRing(place.derivedRole);
  if (colorBy === "list") {
    const [primary, secondary] = orderedListMemberships(place, preferences);
    if (!primary) {
      return { fill: STATUS_COLORS[place.visitStatus], ring: PAPER, strokeWidth: 1.5 };
    }
    return {
      fill: listColor(primary, preferences),
      ring: secondary ? listColor(secondary, preferences) : PAPER,
      strokeWidth: secondary ? 2.5 : 1.5,
    };
  }
  if (colorBy === "category") {
    return {
      fill: CATEGORY_COLORS[place.category],
      ring: role.color,
      strokeWidth: role.width,
    };
  }
  return { fill: STATUS_COLORS[place.visitStatus], ring: role.color, strokeWidth: role.width };
}
