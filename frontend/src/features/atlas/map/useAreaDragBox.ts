import type { Map as MapLibreMap } from "maplibre-gl";
import { type RefObject, useEffect, useEffectEvent, useState } from "react";
import type { AtlasPlaceView } from "../../../api/client";
import type { AtlasProjection } from "../state/viewState";
import {
  filterPlacesInScreenRect,
  isSameGlobePoint,
  normalizeLngNear,
  type ScreenRect,
} from "./mapGeometry";

interface DragBox {
  startX: number;
  startY: number;
  currentX: number;
  currentY: number;
}

interface UseAreaDragBoxOptions {
  containerRef: RefObject<HTMLDivElement | null>;
  mapRef: RefObject<MapLibreMap | null>;
  styleLoadedRef: RefObject<boolean>;
  suppressNextClickRef: RefObject<boolean>;
  areaSelectMode: boolean;
  places: readonly AtlasPlaceView[];
  projection: AtlasProjection;
  onSelectAreaPlaces: (places: AtlasPlaceView[]) => void;
}

const MIN_DRAG_BOX_PX = 6;

function boxRect(box: DragBox): ScreenRect {
  return {
    minX: Math.min(box.startX, box.currentX),
    minY: Math.min(box.startY, box.currentY),
    maxX: Math.max(box.startX, box.currentX),
    maxY: Math.max(box.startY, box.currentY),
  };
}

interface AreaDragListenersOptions {
  container: HTMLElement;
  map: MapLibreMap;
  startsAreaDrag: (event: PointerEvent) => boolean;
  releaseDragPan: (map: MapLibreMap) => void;
  selectPlacesInRect: (map: MapLibreMap, rect: ScreenRect) => void;
  suppressNextClickRef: RefObject<boolean>;
  setDragBox: (box: DragBox | null) => void;
}

function attachAreaDragListeners({
  container,
  map,
  startsAreaDrag,
  releaseDragPan,
  selectPlacesInRect,
  suppressNextClickRef,
  setDragBox,
}: AreaDragListenersOptions): () => void {
  let drag: { pointerId: number; box: DragBox } | null = null;
  let clickResetTimer = 0;

  const pointIn = (event: PointerEvent) => {
    const rect = container.getBoundingClientRect();
    return {
      x: Math.max(0, Math.min(rect.width, event.clientX - rect.left)),
      y: Math.max(0, Math.min(rect.height, event.clientY - rect.top)),
    };
  };
  const endDrag = () => {
    if (drag && container.hasPointerCapture(drag.pointerId)) {
      container.releasePointerCapture(drag.pointerId);
    }
    drag = null;
    setDragBox(null);
    releaseDragPan(map);
  };
  const handlePointerDown = (event: PointerEvent) => {
    if (drag || !startsAreaDrag(event)) {
      return;
    }
    event.preventDefault();
    event.stopPropagation();
    map.dragPan.disable();
    container.setPointerCapture(event.pointerId);
    const { x, y } = pointIn(event);
    drag = {
      pointerId: event.pointerId,
      box: { startX: x, startY: y, currentX: x, currentY: y },
    };
    setDragBox(drag.box);
  };
  const handlePointerMove = (event: PointerEvent) => {
    if (drag?.pointerId !== event.pointerId) {
      return;
    }
    const { x, y } = pointIn(event);
    drag = { ...drag, box: { ...drag.box, currentX: x, currentY: y } };
    setDragBox(drag.box);
  };
  const handlePointerUp = (event: PointerEvent) => {
    if (drag?.pointerId !== event.pointerId) {
      return;
    }
    const rect = boxRect(drag.box);
    endDrag();
    if (rect.maxX - rect.minX >= MIN_DRAG_BOX_PX && rect.maxY - rect.minY >= MIN_DRAG_BOX_PX) {
      suppressNextClickRef.current = true;
      clickResetTimer = window.setTimeout(() => {
        suppressNextClickRef.current = false;
      }, 0);
      selectPlacesInRect(map, rect);
    }
  };
  const handlePointerCancel = (event: PointerEvent) => {
    if (drag?.pointerId === event.pointerId) {
      endDrag();
    }
  };
  const handleKeyDown = (event: KeyboardEvent) => {
    if (event.key === "Escape" && drag) {
      endDrag();
    }
  };

  container.addEventListener("pointerdown", handlePointerDown, true);
  container.addEventListener("pointermove", handlePointerMove);
  container.addEventListener("pointerup", handlePointerUp);
  container.addEventListener("pointercancel", handlePointerCancel);
  window.addEventListener("keydown", handleKeyDown);
  return () => {
    container.removeEventListener("pointerdown", handlePointerDown, true);
    container.removeEventListener("pointermove", handlePointerMove);
    container.removeEventListener("pointerup", handlePointerUp);
    container.removeEventListener("pointercancel", handlePointerCancel);
    window.removeEventListener("keydown", handleKeyDown);
    window.clearTimeout(clickResetTimer);
    drag = null;
  };
}

export function useAreaDragBox({
  containerRef,
  mapRef,
  styleLoadedRef,
  suppressNextClickRef,
  areaSelectMode,
  places,
  projection,
  onSelectAreaPlaces,
}: UseAreaDragBoxOptions): ScreenRect | null {
  const [dragBox, setDragBox] = useState<DragBox | null>(null);

  const startsAreaDrag = useEffectEvent(
    (event: PointerEvent) =>
      event.button === 0 && styleLoadedRef.current && (areaSelectMode || event.shiftKey),
  );

  const releaseDragPan = useEffectEvent((map: MapLibreMap) => {
    if (!areaSelectMode) {
      map.dragPan.enable();
    }
  });

  const selectPlacesInRect = useEffectEvent((map: MapLibreMap, rect: ScreenRect) => {
    const centerLng = map.getCenter().lng;
    const matched = filterPlacesInScreenRect(
      places,
      rect,
      ([lng, lat]) => map.project([normalizeLngNear(lng, centerLng), lat]),
      projection === "globe"
        ? (place, point) => isSameGlobePoint(place, map.unproject([point.x, point.y]))
        : undefined,
    );
    if (matched.length > 0) {
      onSelectAreaPlaces(matched);
    }
  });

  useEffect(() => {
    const map = mapRef.current;
    if (map) {
      map.dragPan[areaSelectMode ? "disable" : "enable"]();
      map.getCanvas().style.cursor = areaSelectMode ? "crosshair" : "";
    }
  }, [mapRef, areaSelectMode]);

  useEffect(() => {
    const container = containerRef.current;
    const map = mapRef.current;
    if (!container || !map) {
      return;
    }
    return attachAreaDragListeners({
      container,
      map,
      startsAreaDrag,
      releaseDragPan,
      selectPlacesInRect,
      suppressNextClickRef,
      setDragBox,
    });
  }, [containerRef, mapRef, suppressNextClickRef]);

  return dragBox ? boxRect(dragBox) : null;
}
