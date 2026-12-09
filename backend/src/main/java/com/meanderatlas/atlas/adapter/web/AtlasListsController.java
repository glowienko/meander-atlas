package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.BulkAssignListRequest;
import com.meanderatlas.atlas.BulkAssignListResultView;
import com.meanderatlas.atlas.DeleteListRequest;
import com.meanderatlas.atlas.DeleteListResultView;
import com.meanderatlas.atlas.ListPreferenceRequest;
import com.meanderatlas.atlas.ListPreferenceView;
import com.meanderatlas.atlas.MergeListRequest;
import com.meanderatlas.atlas.MergeListResultView;
import com.meanderatlas.atlas.application.ManagePlaceLists;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/atlas/lists")
class AtlasListsController {

    private final ManagePlaceLists managePlaceLists;

    AtlasListsController(ManagePlaceLists managePlaceLists) {
        this.managePlaceLists = managePlaceLists;
    }

    @PostMapping(
            value = "/bulk-assign",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    BulkAssignListResultView bulkAssign(@Valid @RequestBody BulkAssignListRequest request) {
        return managePlaceLists.bulkAssign(request);
    }

    @PutMapping(
            value = "/preferences",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    ListPreferenceView updatePreference(@Valid @RequestBody ListPreferenceRequest request) {
        return managePlaceLists.updatePreference(request);
    }

    @PostMapping(
            value = "/merge",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    MergeListResultView mergeList(@Valid @RequestBody MergeListRequest request) {
        return managePlaceLists.merge(request);
    }

    @PostMapping(
            value = "/delete",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    DeleteListResultView deleteList(@Valid @RequestBody DeleteListRequest request) {
        return managePlaceLists.delete(request);
    }
}
