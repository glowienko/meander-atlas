package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.adapter.web.dto.AtlasStatsView;
import com.meanderatlas.atlas.adapter.web.dto.BulkAssignListRequest;
import com.meanderatlas.atlas.adapter.web.dto.BulkAssignListResultView;
import com.meanderatlas.atlas.adapter.web.dto.BulkVisitStatusResultView;
import com.meanderatlas.atlas.adapter.web.dto.CategoryStatView;
import com.meanderatlas.atlas.adapter.web.dto.CountryStatView;
import com.meanderatlas.atlas.adapter.web.dto.DeleteListMode;
import com.meanderatlas.atlas.adapter.web.dto.DeleteListResultView;
import com.meanderatlas.atlas.adapter.web.dto.EarthLandCoverageView;
import com.meanderatlas.atlas.adapter.web.dto.ListFacetView;
import com.meanderatlas.atlas.adapter.web.dto.ListPreferenceView;
import com.meanderatlas.atlas.adapter.web.dto.MergeListResultView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceListsStateView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceVisitStateView;
import com.meanderatlas.atlas.adapter.web.dto.RegionDossierView;
import com.meanderatlas.atlas.adapter.web.dto.RegionScope;
import com.meanderatlas.atlas.adapter.web.dto.RegionSummaryView;
import com.meanderatlas.atlas.adapter.web.dto.RestoreVisitStatesRequest;
import com.meanderatlas.atlas.adapter.web.dto.SearchBboxView;
import com.meanderatlas.atlas.adapter.web.dto.SearchKind;
import com.meanderatlas.atlas.adapter.web.dto.SearchResultView;
import com.meanderatlas.atlas.adapter.web.dto.SubcategoryStatView;
import com.meanderatlas.atlas.adapter.web.dto.UnifiedSearchResponse;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceListsRequest;
import com.meanderatlas.atlas.adapter.web.dto.VisitStateSnapshotView;
import com.meanderatlas.atlas.application.ManagePlaceLists;
import com.meanderatlas.atlas.application.ManagePlaceVisitStates;
import com.meanderatlas.atlas.application.QueryAtlasRegions;
import com.meanderatlas.atlas.application.SearchAtlas;
import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.RegionLevel;
import com.meanderatlas.atlas.domain.lists.ListPreference;
import com.meanderatlas.atlas.domain.stats.AtlasStats;
import com.meanderatlas.atlas.domain.stats.RegionSummary;
import java.util.List;

final class AtlasWebMapper {

    private AtlasWebMapper() {}

    static RegionLevel toRegionLevel(RegionScope scope) {
        return switch (scope) {
            case COUNTRY -> RegionLevel.COUNTRY;
            case ADMIN1 -> RegionLevel.ADMIN1;
        };
    }

    static RegionScope toRegionScope(RegionLevel level) {
        return switch (level) {
            case COUNTRY -> RegionScope.COUNTRY;
            case ADMIN1 -> RegionScope.ADMIN1;
            case CITY ->
                    throw new IllegalStateException(
                            "CITY scope is not exposed in v0.1 regions API");
        };
    }

    static RegionSummaryView toRegionSummaryView(RegionSummary summary) {
        return new RegionSummaryView(
                summary.id(),
                toRegionScope(summary.level()),
                summary.code(),
                summary.countryCode(),
                summary.name(),
                summary.totalPlaces(),
                summary.visitedPlaces(),
                summary.unvisitedPlaces(),
                summary.needsTriagePlaces(),
                summary.completionRatio(),
                summary.minLng(),
                summary.minLat(),
                summary.maxLng(),
                summary.maxLat());
    }

    static RegionDossierView toRegionDossierView(QueryAtlasRegions.RegionDossier dossier) {
        return new RegionDossierView(
                toRegionSummaryView(dossier.region()),
                dossier.childRegions().stream().map(AtlasWebMapper::toRegionSummaryView).toList(),
                dossier.places());
    }

    static AtlasStatsView toStatsView(AtlasStats stats) {
        return new AtlasStatsView(
                stats.totalMappedPlaces(),
                stats.visitedPlaces(),
                stats.unvisitedPlaces(),
                stats.needsTriagePlaces(),
                stats.visitedCountries(),
                stats.totalSavedCountries(),
                stats.visitedAdmin1Regions(),
                stats.totalSavedAdmin1Regions(),
                stats.countries().stream()
                        .map(item ->
                                new CountryStatView(
                                        item.countryCode(),
                                        item.countryName(),
                                        item.totalPlaces(),
                                        item.visitedPlaces()))
                        .toList(),
                new EarthLandCoverageView(
                        stats.earthLandCoverage().countryVisitedAreaKm2(),
                        stats.earthLandCoverage().admin1VisitedAreaKm2(),
                        AtlasStats.EarthLandCoverage.EARTH_LAND_AREA_KM2_EXCLUDING_ANTARCTICA,
                        stats.earthLandCoverage().countryVisitedRatio(),
                        stats.earthLandCoverage().admin1VisitedRatio()),
                stats.categories().stream()
                        .map(item ->
                                new CategoryStatView(
                                        item.category(), item.totalCount(), item.visitedCount()))
                        .toList(),
                stats.topSubcategories().stream()
                        .map(item ->
                                new SubcategoryStatView(
                                        item.subcategory(),
                                        item.category(),
                                        item.totalCount(),
                                        item.visitedCount()))
                        .toList(),
                stats.lists().stream()
                        .map(item ->
                                new ListFacetView(
                                        item.listName(),
                                        item.listKind(),
                                        item.placeCount(),
                                        item.colorHex(),
                                        item.hidden()))
                        .toList());
    }

    static UnifiedSearchResponse toSearchResponse(List<SearchAtlas.SearchResult> results) {
        if (results.isEmpty()) {
            return UnifiedSearchResponse.empty();
        }
        return new UnifiedSearchResponse(
                results.stream().map(AtlasWebMapper::toSearchResultView).toList());
    }

    private static SearchResultView toSearchResultView(SearchAtlas.SearchResult result) {
        SearchBboxView bbox =
                result.bbox() == null
                        ? null
                        : new SearchBboxView(
                                result.bbox().minLng(),
                                result.bbox().minLat(),
                                result.bbox().maxLng(),
                                result.bbox().maxLat());
        return new SearchResultView(
                toSearchKind(result.kind()),
                result.id(),
                result.label(),
                result.sublabel(),
                result.lat(),
                result.lng(),
                result.zoom(),
                bbox,
                result.score());
    }

    private static SearchKind toSearchKind(SearchAtlas.ResultKind kind) {
        return switch (kind) {
            case PLACE -> SearchKind.PLACE;
            case CITY -> SearchKind.CITY;
            case ADMIN1 -> SearchKind.ADMIN1;
            case COUNTRY -> SearchKind.COUNTRY;
        };
    }

    static VisitStateSnapshotView toVisitStateSnapshot(PlaceVisitState state) {
        return new VisitStateSnapshotView(
                state.placeId().value(),
                state.status(),
                state.source(),
                state.visitCount(),
                state.firstVisitedAt(),
                state.lastVisitedAt());
    }

    static PlaceVisitStateView toPlaceVisitStateView(
            ManagePlaceVisitStates.SingleUpdateResult result) {
        PlaceVisitState updated = result.current();
        return new PlaceVisitStateView(
                updated.placeId().value(),
                updated.status(),
                updated.source(),
                updated.visitCount(),
                updated.firstVisitedAt(),
                updated.lastVisitedAt(),
                toVisitStateSnapshot(result.previous()));
    }

    static BulkVisitStatusResultView toBulkVisitStatusResultView(
            ManagePlaceVisitStates.BulkUpdateResult result) {
        return new BulkVisitStatusResultView(
                result.updatedCount(),
                result.previousStates().stream()
                        .map(AtlasWebMapper::toVisitStateSnapshot)
                        .toList());
    }

    static List<ManagePlaceVisitStates.VisitSnapshot> toVisitSnapshots(
            RestoreVisitStatesRequest request) {
        return request.snapshots().stream()
                .map(snapshot ->
                        new ManagePlaceVisitStates.VisitSnapshot(
                                snapshot.placeId(),
                                snapshot.status(),
                                snapshot.source(),
                                snapshot.visitCount(),
                                snapshot.firstVisitedAt(),
                                snapshot.lastVisitedAt()))
                .toList();
    }

    static List<ManagePlaceLists.ListEntryInput> toListEntries(UpdatePlaceListsRequest request) {
        return request.lists().stream()
                .map(entry ->
                        new ManagePlaceLists.ListEntryInput(entry.listName(), entry.listKind()))
                .toList();
    }

    static PlaceListsStateView toPlaceListsStateView(ManagePlaceLists.PlaceListsResult result) {
        return new PlaceListsStateView(
                result.placeId(), result.derivedRole(), result.memberships());
    }

    static ManagePlaceLists.BulkAssignCommand toBulkAssignCommand(BulkAssignListRequest request) {
        ManagePlaceLists.AssignMode mode =
                switch (request.mode()) {
                    case ADD -> ManagePlaceLists.AssignMode.ADD;
                    case MOVE -> ManagePlaceLists.AssignMode.MOVE;
                };
        return new ManagePlaceLists.BulkAssignCommand(
                request.placeIds(),
                request.targetListName(),
                request.listKind(),
                mode,
                request.sourceListName());
    }

    static BulkAssignListResultView toBulkAssignResultView(
            ManagePlaceLists.BulkAssignResult result) {
        return new BulkAssignListResultView(
                result.assignedCount(),
                result.removedCount(),
                result.targetListName(),
                result.listKind());
    }

    static MergeListResultView toMergeListResultView(ManagePlaceLists.MergeResult result) {
        return new MergeListResultView(
                result.sourceListName(),
                result.targetListName(),
                result.targetListKind(),
                result.updatedPlaceCount(),
                result.removedSourceMemberships());
    }

    static ManagePlaceLists.DeleteMode toDeleteMode(DeleteListMode mode) {
        return switch (mode) {
            case REMOVE_LIST_ONLY -> ManagePlaceLists.DeleteMode.REMOVE_LIST_ONLY;
            case DELETE_PLACES -> ManagePlaceLists.DeleteMode.DELETE_PLACES;
        };
    }

    static DeleteListResultView toDeleteListResultView(ManagePlaceLists.DeleteResult result) {
        DeleteListMode mode =
                switch (result.mode()) {
                    case REMOVE_LIST_ONLY -> DeleteListMode.REMOVE_LIST_ONLY;
                    case DELETE_PLACES -> DeleteListMode.DELETE_PLACES;
                };
        return new DeleteListResultView(
                result.listName(), mode, result.affectedMemberships(), result.deletedPlaces());
    }

    static ListPreferenceView toListPreferenceView(ListPreference preference) {
        return new ListPreferenceView(
                preference.listName(), preference.colorHex(), preference.hidden());
    }
}
