package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.adapter.web.dto.BulkVisitStatusRequest;
import com.meanderatlas.atlas.adapter.web.dto.BulkVisitStatusResultView;
import com.meanderatlas.atlas.adapter.web.dto.RestoreVisitStatesRequest;
import com.meanderatlas.atlas.adapter.web.dto.RestoreVisitStatesResultView;
import com.meanderatlas.atlas.application.ManagePlaceVisitStates;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/atlas/places")
class AtlasBulkVisitController {

    private final ManagePlaceVisitStates managePlaceVisitStates;

    AtlasBulkVisitController(ManagePlaceVisitStates managePlaceVisitStates) {
        this.managePlaceVisitStates = managePlaceVisitStates;
    }

    @PatchMapping(
            value = "/bulk-visit-status",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    BulkVisitStatusResultView bulkUpdateVisitStatus(
            @Valid @RequestBody BulkVisitStatusRequest request) {
        return AtlasWebMapper.toBulkVisitStatusResultView(
                managePlaceVisitStates.bulkUpdateStatus(
                        request.placeIds(), request.targetStatus()));
    }

    @PostMapping(
            value = "/bulk-visit-status/restore",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    RestoreVisitStatesResultView restoreVisitStates(
            @Valid @RequestBody RestoreVisitStatesRequest request) {
        int restoredCount =
                managePlaceVisitStates.restore(AtlasWebMapper.toVisitSnapshots(request));
        return new RestoreVisitStatesResultView(restoredCount);
    }
}
