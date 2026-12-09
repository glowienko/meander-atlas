# MeanderAtlas REST Endpoints

| Method | Path | Query / Request | Response | Operation / Controller |
|---|---|---|---|---|
| POST | /api/v1/atlas/boundaries/seed | force | 200 BoundarySeedResultView | seedBoundaries / AtlasBoundariesController |
| GET | /api/v1/atlas/health | — | 200 AtlasHealthView | health / AtlasHealthController |
| POST | /api/v1/atlas/lists/bulk-assign | BulkAssignListRequest | 200 BulkAssignListResultView | bulkAssign / AtlasListsController |
| POST | /api/v1/atlas/lists/delete | DeleteListRequest | 200 DeleteListResultView | deleteList / AtlasListsController |
| POST | /api/v1/atlas/lists/merge | MergeListRequest | 200 MergeListResultView | mergeList / AtlasListsController |
| PUT | /api/v1/atlas/lists/preferences | ListPreferenceRequest | 200 ListPreferenceView | updatePreference / AtlasListsController |
| GET | /api/v1/atlas/places | admin1Id, category, countryCode, derivedRole, list, maxLat, maxLng, minLat, minLng, q, visitStatus | 200 AtlasPlacesResponse | places / AtlasPlacesController |
| PATCH | /api/v1/atlas/places/bulk-visit-status | BulkVisitStatusRequest | 200 BulkVisitStatusResultView | bulkUpdateVisitStatus / AtlasBulkVisitController |
| POST | /api/v1/atlas/places/bulk-visit-status/restore | RestoreVisitStatesRequest | 200 RestoreVisitStatesResultView | restoreVisitStates / AtlasBulkVisitController |
| DELETE | /api/v1/atlas/places/{id} | — | 204 | deletePlace / AtlasPlacesController |
| PATCH | /api/v1/atlas/places/{id}/category | UpdatePlaceCategoryRequest | 200 PlaceCategoryStateView | updateCategory / AtlasPlacesController |
| PUT | /api/v1/atlas/places/{id}/lists | UpdatePlaceListsRequest | 200 PlaceListsStateView | updateLists / AtlasPlacesController |
| PATCH | /api/v1/atlas/places/{id}/note | UpdatePlaceNoteRequest | 200 PlaceNoteStateView | updateNote / AtlasPlacesController |
| PATCH | /api/v1/atlas/places/{id}/visit-status | UpdatePlaceVisitStatusRequest | 200 PlaceVisitStateView | updateVisitStatus / AtlasPlacesController |
| GET | /api/v1/atlas/regions | category, countryCode, derivedRole, level, list, q | 200 RegionSummaryView[] | regions / AtlasRegionsController |
| GET | /api/v1/atlas/regions/{level}/{code} | — | 200 RegionDossierView | regionDossier / AtlasRegionsController |
| GET | /api/v1/atlas/search | limit, q | 200 UnifiedSearchResponse | search / AtlasSearchController |
| GET | /api/v1/atlas/stats | — | 200 AtlasStatsView | stats / AtlasStatsController |
| GET | /api/v1/atlas/tiles/regions/{level}/{z}/{x}/{y}.mvt | countryCode | 200 application/vnd.mapbox-vector-tile | regionTile / AtlasBoundariesController |
| POST | /api/v1/imports/enrich | background, dryRun, limit | 200 EnrichmentBatchResultView | enrich / ImportController |
| POST | /api/v1/imports/enrichment/retry | includeNoMatch | 200 ResolutionRetryView | retryRetryableEnrichments / ImportController |
| POST | /api/v1/imports/local | force, googleAccount | 200 LocalImportSummaryView | importLocal / ImportController |
| POST | /api/v1/imports/materialize-offline | — | 200 OfflineMaterializationSummaryView | materializeOffline / ImportController |
| GET | /api/v1/imports/status | — | 200 ImportStatusView | status / ImportController |
