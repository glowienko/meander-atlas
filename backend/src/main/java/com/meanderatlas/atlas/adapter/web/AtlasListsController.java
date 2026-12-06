package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.BulkAssignListRequest;
import com.meanderatlas.atlas.BulkAssignListResultView;
import com.meanderatlas.atlas.DeleteListRequest;
import com.meanderatlas.atlas.DeleteListResultView;
import com.meanderatlas.atlas.ListPreferenceRequest;
import com.meanderatlas.atlas.ListPreferenceView;
import com.meanderatlas.atlas.MergeListRequest;
import com.meanderatlas.atlas.MergeListResultView;
import com.meanderatlas.atlas.application.BulkAssignPlacesToList;
import com.meanderatlas.atlas.application.DeleteList;
import com.meanderatlas.atlas.application.MergeList;
import com.meanderatlas.atlas.application.UpdateListPreference;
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

    private final BulkAssignPlacesToList bulkAssignPlacesToList;
    private final UpdateListPreference updateListPreference;
    private final MergeList mergeList;
    private final DeleteList deleteList;

    AtlasListsController(
            BulkAssignPlacesToList bulkAssignPlacesToList,
            UpdateListPreference updateListPreference,
            MergeList mergeList,
            DeleteList deleteList) {
        this.bulkAssignPlacesToList = bulkAssignPlacesToList;
        this.updateListPreference = updateListPreference;
        this.mergeList = mergeList;
        this.deleteList = deleteList;
    }

    @PostMapping(
            value = "/bulk-assign",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    BulkAssignListResultView bulkAssign(@Valid @RequestBody BulkAssignListRequest request) {
        return bulkAssignPlacesToList.execute(request);
    }

    @PutMapping(
            value = "/preferences",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    ListPreferenceView updatePreference(@Valid @RequestBody ListPreferenceRequest request) {
        return updateListPreference.execute(request);
    }

    @PostMapping(
            value = "/merge",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    MergeListResultView mergeList(@Valid @RequestBody MergeListRequest request) {
        return mergeList.execute(request);
    }

    @PostMapping(
            value = "/delete",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    DeleteListResultView deleteList(@Valid @RequestBody DeleteListRequest request) {
        return deleteList.execute(request);
    }
}
