# MeanderAtlas Domain Context

Use this map for entity lifecycles and cross-layer navigation. Code and generated contracts remain authoritative for signatures and columns.

## Core entities

- **Place:** A user-owned canonical location with coordinates, external IDs, category, derived role, and optional enrichment data.
- **PlaceVisitState:** Per-user place status (`UNVISITED`, `VISITED`, `NEEDS_TRIAGE`), source, visit count, and first/last visit timestamps.
- **PlaceMembership:** A user-level `(place_id, list_name)` list assignment with kind, note, tags, source URL, and saved timestamp.
- **ListPreference:** Per-user `(list_name)` presentation state (`color_hex`, `hidden`); it never filters domain queries and preserves empty lists.
- **RegionBoundary:** A `COUNTRY`, `ADMIN1`, or `CITY` boundary with full and simplified PostGIS geometry; country and admin1 coverage stay separate.
- **City:** A GeoNames location with stable ID, names, country/admin1 codes, population, and geometry for unified search and focus.
- **ImportBatch:** An idempotent ingestion run keyed by user, Google account, and content hash; it owns imported source records.
- **ResolutionJob:** Persisted coordinate lookup or catalog enrichment work, including scheduling, attempts, outcome, and last error.

## Precedence and lifecycle rules

- **Visit source:** `MANUAL > REVIEW > TIMELINE` (`MANUAL_SINGLE` and `MANUAL_BULK` are manual); repeated timeline observations inside the stored interval are idempotent.
- **List kind:** `REVIEW > FAVORITE > WANT_TO_GO > CUSTOM`; imports keep the strongest kind, while explicit place-list edits stay authoritative until a later import re-escalates them.
- **Category source:** `MANUAL > OPEN_CATALOG > HEURISTIC`; enrichment cannot replace manual categorization or erase a catalog category with a different value.
- **Coordinates:** `GOOGLE_TEMP` requires an explicit 30-day TTL; offline Takeout S2 decoding yields approximate `TAKEOUT_S2_APPROX` coordinates until an exact anchor is available.
- **Visit states:** `UNVISITED` has zero visits and no timestamps; `VISITED` has a source and at least one visit; every non-unvisited state has a source.
- **Memberships:** Explicit edits replace non-review memberships; review memberships remain separate, and deleted empty lists retain preferences for restoration.
- **Enrichment outages:** Read `docs/adr/0006-enrichment-provider-resilience.md` before changing fallback, cooldown, retry, or provider-outage behavior.
- **Schema history:** Read `contracts/schema.sql` for the live shape; use numbered Flyway migrations only when changing schema or auditing its evolution.

## Concept navigation

| Concept | Backend entry point | Frontend entry point |
|---|---|---|
| Place query and filters | `backend/src/main/java/com/meanderatlas/atlas/application/QueryAtlasPlaces.java` | `frontend/src/features/atlas/state/useAtlasQueries.ts` |
| Workspace selection and focus | `backend/src/main/java/com/meanderatlas/atlas/application/SearchAtlas.java` | `frontend/src/features/atlas/state/useAtlasWorkspace.ts` |
| Map rendering and area selection | `backend/src/main/java/com/meanderatlas/atlas/application/QueryAtlasPlaces.java` | `frontend/src/features/atlas/map/AtlasMapView.tsx` |
| Visit state edits | `backend/src/main/java/com/meanderatlas/atlas/application/ManagePlaceVisitStates.java` | `frontend/src/features/atlas/panels/PlaceDetailCard.tsx` |
| List membership and preferences | `backend/src/main/java/com/meanderatlas/atlas/application/ManagePlaceLists.java` | `frontend/src/features/atlas/lists/ListPreferencesPanel.tsx` |
| Place import and merge | `backend/src/main/java/com/meanderatlas/atlas/application/ImportAtlasPlace.java` | `frontend/src/features/ingestion/useLocalImport.ts` |
| Local source ingestion | `backend/src/main/java/com/meanderatlas/ingestion/application/ImportLocalDirectory.java` | `frontend/src/features/ingestion/SyncImportsButton.tsx` |
| Resolution status and retry | `backend/src/main/java/com/meanderatlas/ingestion/application/GetImportStatus.java` | `frontend/src/features/ingestion/ImportStatusBadge.tsx` |
| Region dossiers and travel stats | `backend/src/main/java/com/meanderatlas/atlas/application/QueryAtlasRegions.java` | `frontend/src/features/atlas/panels/RegionDossierDrawer.tsx` |
| City/place/region omnibox | `backend/src/main/java/com/meanderatlas/atlas/application/SearchAtlas.java` | `frontend/src/features/atlas/search/AtlasOmnibox.tsx` |
| Category enrichment | `backend/src/main/java/com/meanderatlas/atlas/application/ManagePlaceEnrichment.java` | `frontend/src/features/atlas/panels/PlaceDetailCard.tsx` |
| Shared source/status enums | `backend/src/main/java/com/meanderatlas/shared/` | `frontend/src/api/client.ts` |
