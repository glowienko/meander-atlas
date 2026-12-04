import type { RefObject } from "react";
import type { AtlasPlaceView, RegionLevel, SearchResultView } from "../../api/client";
import type { AtlasMapHandle } from "./AtlasMapView";

const CITY_OMNIBOX_ZOOM = 10;

export interface OmniboxSelectionTarget {
  mapRef: RefObject<AtlasMapHandle | null>;
  statsOpen: boolean;
  dossierOpen: boolean;
  places: readonly AtlasPlaceView[];
  onSelectRegion: (level: RegionLevel, code: string) => void;
  onFocusPlace: (place: AtlasPlaceView) => void;
}

export function useOmniboxSelection(target: OmniboxSelectionTarget) {
  return (result: SearchResultView) => {
    const overlays = {
      statsOpen: target.statsOpen,
      dossierOpen: target.dossierOpen,
      placeDetailOpen: false,
    };
    if (result.kind === "CITY") {
      target.mapRef.current?.flyTo(
        { lng: result.lng, lat: result.lat },
        overlays,
        CITY_OMNIBOX_ZOOM,
      );
      return;
    }
    if (result.kind === "PLACE") {
      const place = target.places.find((candidate) => candidate.id === result.id);
      if (place) {
        target.onFocusPlace(place);
        return;
      }
      target.mapRef.current?.flyTo({ lng: result.lng, lat: result.lat }, overlays);
      return;
    }
    target.onSelectRegion(result.kind === "COUNTRY" ? "COUNTRY" : "ADMIN1", result.id);
  };
}
