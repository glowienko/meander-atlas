package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.atlas.BulkVisitStatusRequest;
import com.meanderatlas.atlas.BulkVisitStatusResultView;
import com.meanderatlas.atlas.RestoreVisitStatesRequest;
import com.meanderatlas.atlas.RestoreVisitStatesResultView;
import com.meanderatlas.atlas.application.BulkUpdatePlaceVisitStatus;
import com.meanderatlas.atlas.application.RestorePlaceVisitStates;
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

    private final BulkUpdatePlaceVisitStatus bulkUpdatePlaceVisitStatus;
    private final RestorePlaceVisitStates restorePlaceVisitStates;

    AtlasBulkVisitController(
            BulkUpdatePlaceVisitStatus bulkUpdatePlaceVisitStatus,
            RestorePlaceVisitStates restorePlaceVisitStates) {
        this.bulkUpdatePlaceVisitStatus = bulkUpdatePlaceVisitStatus;
        this.restorePlaceVisitStates = restorePlaceVisitStates;
    }

    @PatchMapping(
            value = "/bulk-visit-status",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    BulkVisitStatusResultView bulkUpdateVisitStatus(
            @Valid @RequestBody BulkVisitStatusRequest request) {
        return bulkUpdatePlaceVisitStatus.execute(request);
    }

    @PostMapping(
            value = "/bulk-visit-status/restore",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    RestoreVisitStatesResultView restoreVisitStates(
            @Valid @RequestBody RestoreVisitStatesRequest request) {
        return restorePlaceVisitStates.execute(request);
    }
}
