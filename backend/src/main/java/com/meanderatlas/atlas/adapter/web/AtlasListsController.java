package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.adapter.web.dto.BulkAssignListRequest;
import com.meanderatlas.atlas.adapter.web.dto.BulkAssignListResultView;
import com.meanderatlas.atlas.adapter.web.dto.DeleteListRequest;
import com.meanderatlas.atlas.adapter.web.dto.DeleteListResultView;
import com.meanderatlas.atlas.adapter.web.dto.ListPreferenceRequest;
import com.meanderatlas.atlas.adapter.web.dto.ListPreferenceView;
import com.meanderatlas.atlas.adapter.web.dto.MergeListRequest;
import com.meanderatlas.atlas.adapter.web.dto.MergeListResultView;
import com.meanderatlas.atlas.application.ManagePlaceLists;
import com.meanderatlas.atlas.domain.lists.ListPreference;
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
        return AtlasWebMapper.toBulkAssignResultView(
                managePlaceLists.bulkAssign(AtlasWebMapper.toBulkAssignCommand(request)));
    }

    @PutMapping(
            value = "/preferences",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    ListPreferenceView updatePreference(@Valid @RequestBody ListPreferenceRequest request) {
        ListPreference preference =
                managePlaceLists.updatePreference(
                        new ListPreference(
                                request.listName(), request.colorHex(), request.hidden()));
        return AtlasWebMapper.toListPreferenceView(preference);
    }

    @PostMapping(
            value = "/merge",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    MergeListResultView mergeList(@Valid @RequestBody MergeListRequest request) {
        return AtlasWebMapper.toMergeListResultView(
                managePlaceLists.merge(
                        request.sourceListName(),
                        request.targetListName(),
                        request.targetListKind()));
    }

    @PostMapping(
            value = "/delete",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    DeleteListResultView deleteList(@Valid @RequestBody DeleteListRequest request) {
        return AtlasWebMapper.toDeleteListResultView(
                managePlaceLists.delete(
                        request.listName(), AtlasWebMapper.toDeleteMode(request.mode())));
    }
}
