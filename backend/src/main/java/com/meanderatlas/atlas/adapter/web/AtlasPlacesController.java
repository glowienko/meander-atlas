package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.AtlasPlaceFilterQuery;
import com.meanderatlas.atlas.AtlasPlacesResponse;
import com.meanderatlas.atlas.PlaceCategoryStateView;
import com.meanderatlas.atlas.PlaceListsStateView;
import com.meanderatlas.atlas.PlaceNoteStateView;
import com.meanderatlas.atlas.PlaceVisitStateView;
import com.meanderatlas.atlas.UpdatePlaceCategoryRequest;
import com.meanderatlas.atlas.UpdatePlaceListsRequest;
import com.meanderatlas.atlas.UpdatePlaceNoteRequest;
import com.meanderatlas.atlas.UpdatePlaceVisitStatusRequest;
import com.meanderatlas.atlas.application.DeletePlace;
import com.meanderatlas.atlas.application.QueryAtlasPlaces;
import com.meanderatlas.atlas.application.UpdatePlaceCategory;
import com.meanderatlas.atlas.application.UpdatePlaceLists;
import com.meanderatlas.atlas.application.UpdatePlaceNote;
import com.meanderatlas.atlas.application.UpdatePlaceVisitStatus;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.VisitStatus;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/atlas/places")
class AtlasPlacesController {

    private final QueryAtlasPlaces queryAtlasPlaces;
    private final UpdatePlaceVisitStatus updatePlaceVisitStatus;
    private final UpdatePlaceCategory updatePlaceCategory;
    private final UpdatePlaceNote updatePlaceNote;
    private final UpdatePlaceLists updatePlaceLists;
    private final DeletePlace deletePlace;

    AtlasPlacesController(
            QueryAtlasPlaces queryAtlasPlaces,
            UpdatePlaceVisitStatus updatePlaceVisitStatus,
            UpdatePlaceCategory updatePlaceCategory,
            UpdatePlaceNote updatePlaceNote,
            UpdatePlaceLists updatePlaceLists,
            DeletePlace deletePlace) {
        this.queryAtlasPlaces = queryAtlasPlaces;
        this.updatePlaceVisitStatus = updatePlaceVisitStatus;
        this.updatePlaceCategory = updatePlaceCategory;
        this.updatePlaceNote = updatePlaceNote;
        this.updatePlaceLists = updatePlaceLists;
        this.deletePlace = deletePlace;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    AtlasPlacesResponse places(
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(required = false) @Nullable VisitStatus visitStatus,
            @RequestParam(required = false) @Nullable DerivedRole derivedRole,
            @RequestParam(name = "category", required = false)
                    @Nullable List<PlaceCategory> categories,
            @RequestParam(name = "list", required = false) @Nullable List<String> lists,
            @RequestParam(required = false) @Nullable String countryCode,
            @RequestParam(required = false) @Nullable UUID admin1Id,
            @RequestParam(required = false) @Nullable Double minLng,
            @RequestParam(required = false) @Nullable Double minLat,
            @RequestParam(required = false) @Nullable Double maxLng,
            @RequestParam(required = false) @Nullable Double maxLat) {
        return queryAtlasPlaces.execute(
                new AtlasPlaceFilterQuery(
                        q,
                        visitStatus,
                        derivedRole,
                        categories == null ? List.of() : categories,
                        lists == null ? List.of() : lists,
                        countryCode,
                        admin1Id,
                        minLng,
                        minLat,
                        maxLng,
                        maxLat));
    }

    @PatchMapping(
            value = "/{id}/visit-status",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    PlaceVisitStateView updateVisitStatus(
            @PathVariable UUID id, @Valid @RequestBody UpdatePlaceVisitStatusRequest request) {
        return updatePlaceVisitStatus.execute(id, request);
    }

    @PatchMapping(
            value = "/{id}/category",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    PlaceCategoryStateView updateCategory(
            @PathVariable UUID id, @Valid @RequestBody UpdatePlaceCategoryRequest request) {
        return updatePlaceCategory.execute(id, request);
    }

    @PatchMapping(
            value = "/{id}/note",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    PlaceNoteStateView updateNote(
            @PathVariable UUID id, @Valid @RequestBody UpdatePlaceNoteRequest request) {
        return updatePlaceNote.execute(id, request);
    }

    @PutMapping(
            value = "/{id}/lists",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    PlaceListsStateView updateLists(
            @PathVariable UUID id, @Valid @RequestBody UpdatePlaceListsRequest request) {
        return updatePlaceLists.execute(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deletePlace(@PathVariable UUID id) {
        deletePlace.execute(id);
    }
}
