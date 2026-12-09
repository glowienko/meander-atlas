import type { AtlasPlaceView } from "../api/client";

export const SAMPLE_PLACE: AtlasPlaceView = {
  id: "11111111-1111-1111-1111-111111111111",
  canonicalName: "Wawel Royal Castle",
  lat: 50.054,
  lng: 19.935,
  category: "LANDMARK",
  subcategory: "castle",
  categorySource: "HEURISTIC",
  coordSource: "TAKEOUT",
  derivedRole: "MUST_SEE",
  visitStatus: "UNVISITED",
  visitCount: 0,
  countryCode: "PL",
  admin1Code: "PL-12",
  admin1Name: "Małopolskie",
  cityName: "Krakow",
  memberships: [
    {
      listName: "Starred",
      listKind: "STARRED",
      note: "Must visit hill",
      sourceUrl: "https://maps.google.com/?cid=123",
    },
  ],
};

export const SECOND_PLACE: AtlasPlaceView = {
  ...SAMPLE_PLACE,
  id: "22222222-2222-2222-2222-222222222222",
  canonicalName: "Hala Targowa",
  category: "RESTAURANT",
  subcategory: "market",
  derivedRole: "FAVORITE",
};
