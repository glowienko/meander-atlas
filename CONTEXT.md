# MeanderAtlas Domain Context

Use this map for entity lifecycles and cross-layer navigation. Code and generated contracts remain authoritative for signatures, enum members, and columns.

## Core entities

- **Place:** User-owned canonical location with coordinates, external IDs, category, derived role, and optional enrichment data.
- **PlaceVisitState:** Per-user visit lifecycle, source, count, and first/last visit timestamps.
- **PlaceMembership:** User-level `(place_id, list_name)` list assignment with kind, note, tags, source URL, and saved timestamp.
- **ListPreference:** Per-user `(list_name)` presentation state (`color_hex`, `hidden`); never filters domain queries and preserves empty lists.
- **RegionBoundary:** `COUNTRY`, `ADMIN1`, or `CITY` boundary with full and simplified PostGIS geometry; country and admin1 coverage stay separate.
- **City:** GeoNames location with stable ID, names, country/admin1 codes, population, and geometry for unified search and focus.
- **ImportBatch:** Idempotent ingestion run keyed by user, Google account, and content hash; owns imported source records.
- **ResolutionJob:** Persisted coordinate lookup or catalog enrichment work, including scheduling, attempts, outcome, and last error.

## Authoritative rules and precedence

- **Visit precedence & invariants:** `backend/src/main/java/com/meanderatlas/shared/VisitStatus.java`, `backend/src/main/java/com/meanderatlas/shared/VisitSource.java`, `backend/src/main/java/com/meanderatlas/atlas/domain/PlaceVisitState.java`
- **List kind precedence:** `backend/src/main/java/com/meanderatlas/shared/ListKind.java`, `backend/src/main/java/com/meanderatlas/atlas/adapter/persistence/ListKindRankSql.java`
- **Category precedence:** `backend/src/main/java/com/meanderatlas/shared/CategorySource.java`, `backend/src/main/java/com/meanderatlas/atlas/application/ManagePlaceEnrichment.java`, `backend/src/main/java/com/meanderatlas/atlas/application/EditAtlasPlace.java`
- **Coordinate sources & TTL:** `backend/src/main/java/com/meanderatlas/shared/CoordSource.java`, `backend/src/main/java/com/meanderatlas/atlas/adapter/persistence/JdbcPlaceImportRepository.java`, `contracts/schema.sql`
- **Derived roles:** `backend/src/main/java/com/meanderatlas/shared/DerivedRole.java`, `backend/src/main/java/com/meanderatlas/atlas/domain/DerivedRoleResolver.java`
- **Enrichment outages:** `docs/adr/0006-enrichment-provider-resilience.md`
- **Schema shape:** `contracts/schema.sql` (edit or audit evolution in `backend/src/main/resources/db/migration/` only when changing schema)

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
