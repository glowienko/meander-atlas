import type { AtlasPlaceView, RegionLevel, SearchResultView } from "../../api/client";
import type { FocusedCity } from "./CityFocusPill";

const CITY_OMNIBOX_ZOOM = 10;

export interface OmniboxSelectionTarget {
  places: readonly AtlasPlaceView[];
  onSelectRegion: (level: RegionLevel, code: string) => void;
  onFocusPlace: (place: AtlasPlaceView) => void;
  onFocusCity: (city: FocusedCity, targetZoom: number) => void;
  onRevealHiddenPlace: (result: SearchResultView) => void;
}

export function useOmniboxSelection(target: OmniboxSelectionTarget) {
  return (result: SearchResultView) => {
    if (result.kind === "CITY") {
      target.onFocusCity(
        {
          id: result.id,
          name: result.label,
          countryCode: result.sublabel ?? "",
          lat: result.lat,
          lng: result.lng,
        },
        result.zoom ?? CITY_OMNIBOX_ZOOM,
      );
      return;
    }
    if (result.kind === "PLACE") {
      const place = target.places.find((candidate) => candidate.id === result.id);
      if (place) {
        target.onFocusPlace(place);
        return;
      }
      target.onRevealHiddenPlace(result);
      return;
    }
    target.onSelectRegion(result.kind === "COUNTRY" ? "COUNTRY" : "ADMIN1", result.id);
  };
}
