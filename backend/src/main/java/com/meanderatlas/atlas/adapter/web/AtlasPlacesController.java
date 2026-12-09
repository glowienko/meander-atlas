package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.AtlasPlaceFilterQuery;
import com.meanderatlas.atlas.AtlasPlacesResponse;
import com.meanderatlas.atlas.adapter.web.dto.PlaceCategoryStateView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceListsStateView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceNoteStateView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceVisitStateView;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceCategoryRequest;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceListsRequest;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceNoteRequest;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceVisitStatusRequest;
import com.meanderatlas.atlas.application.EditAtlasPlace;
import com.meanderatlas.atlas.application.ManagePlaceLists;
import com.meanderatlas.atlas.application.ManagePlaceVisitStates;
import com.meanderatlas.atlas.application.QueryAtlasPlaces;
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
    private final ManagePlaceVisitStates managePlaceVisitStates;
    private final EditAtlasPlace editAtlasPlace;
    private final ManagePlaceLists managePlaceLists;

    AtlasPlacesController(
            QueryAtlasPlaces queryAtlasPlaces,
            ManagePlaceVisitStates managePlaceVisitStates,
            EditAtlasPlace editAtlasPlace,
            ManagePlaceLists managePlaceLists) {
        this.queryAtlasPlaces = queryAtlasPlaces;
        this.managePlaceVisitStates = managePlaceVisitStates;
        this.editAtlasPlace = editAtlasPlace;
        this.managePlaceLists = managePlaceLists;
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
        return AtlasWebMapper.toPlaceVisitStateView(
                managePlaceVisitStates.updateStatus(id, request.status()));
    }

    @PatchMapping(
            value = "/{id}/category",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    PlaceCategoryStateView updateCategory(
            @PathVariable UUID id, @Valid @RequestBody UpdatePlaceCategoryRequest request) {
        EditAtlasPlace.CategoryResult result =
                editAtlasPlace.updateCategory(id, request.category(), request.subcategory());
        return new PlaceCategoryStateView(
                result.placeId(), result.category(), result.subcategory(), result.categorySource());
    }

    @PatchMapping(
            value = "/{id}/note",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    PlaceNoteStateView updateNote(
            @PathVariable UUID id, @Valid @RequestBody UpdatePlaceNoteRequest request) {
        EditAtlasPlace.NoteResult result = editAtlasPlace.updateNote(id, request.personalNote());
        return new PlaceNoteStateView(result.placeId(), result.personalNote());
    }

    @PutMapping(
            value = "/{id}/lists",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    PlaceListsStateView updateLists(
            @PathVariable UUID id, @Valid @RequestBody UpdatePlaceListsRequest request) {
        return AtlasWebMapper.toPlaceListsStateView(
                managePlaceLists.updateLists(id, AtlasWebMapper.toListEntries(request)));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deletePlace(@PathVariable UUID id) {
        editAtlasPlace.deletePlace(id);
    }
}
