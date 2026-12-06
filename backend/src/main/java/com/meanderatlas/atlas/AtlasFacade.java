package com.meanderatlas.atlas;

import com.meanderatlas.atlas.application.ApplyHeuristicCategories;
import com.meanderatlas.atlas.application.ApplyPlaceEnrichment;
import com.meanderatlas.atlas.application.AttachCsvMembershipByCid;
import com.meanderatlas.atlas.application.FindPlaceEnrichmentTargets;
import com.meanderatlas.atlas.application.QueryAtlasPlaces;
import com.meanderatlas.atlas.application.ReconcileTimelineVisit;
import com.meanderatlas.atlas.application.UpsertImportedPlace;
import com.meanderatlas.shared.PlaceId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class AtlasFacade {

    private final QueryAtlasPlaces queryAtlasPlaces;
    private final UpsertImportedPlace upsertImportedPlace;
    private final AttachCsvMembershipByCid attachCsvMembershipByCid;
    private final ReconcileTimelineVisit reconcileTimelineVisit;
    private final FindPlaceEnrichmentTargets findPlaceEnrichmentTargets;
    private final ApplyPlaceEnrichment applyPlaceEnrichment;
    private final ApplyHeuristicCategories applyHeuristicCategories;

    public AtlasFacade(
            QueryAtlasPlaces queryAtlasPlaces,
            UpsertImportedPlace upsertImportedPlace,
            AttachCsvMembershipByCid attachCsvMembershipByCid,
            ReconcileTimelineVisit reconcileTimelineVisit,
            FindPlaceEnrichmentTargets findPlaceEnrichmentTargets,
            ApplyPlaceEnrichment applyPlaceEnrichment,
            ApplyHeuristicCategories applyHeuristicCategories) {
        this.queryAtlasPlaces = queryAtlasPlaces;
        this.upsertImportedPlace = upsertImportedPlace;
        this.attachCsvMembershipByCid = attachCsvMembershipByCid;
        this.reconcileTimelineVisit = reconcileTimelineVisit;
        this.findPlaceEnrichmentTargets = findPlaceEnrichmentTargets;
        this.applyPlaceEnrichment = applyPlaceEnrichment;
        this.applyHeuristicCategories = applyHeuristicCategories;
    }

    public AtlasPlacesResponse places(AtlasPlaceFilterQuery filter) {
        return queryAtlasPlaces.execute(filter);
    }

    public UpsertedPlaceView upsertImportedPlace(ImportedPlaceUpsertCommand command) {
        return upsertImportedPlace.execute(command);
    }

    public Optional<PlaceId> attachCsvMembershipByCid(AttachCsvMembershipCommand command) {
        return attachCsvMembershipByCid.execute(command);
    }

    public TimelineReconciliationOutcome reconcileTimelineVisit(TimelineVisitSignal signal) {
        return reconcileTimelineVisit.execute(signal);
    }

    public List<PlaceId> findPlaceIdsNeedingEnrichment() {
        return findPlaceEnrichmentTargets.findIdsNeedingEnrichment(null);
    }

    public List<PlaceId> findPlaceIdsNeedingEnrichment(List<PlaceId> candidates) {
        return candidates.isEmpty()
                ? List.of()
                : findPlaceEnrichmentTargets.findIdsNeedingEnrichment(candidates);
    }

    public List<PlaceEnrichmentTargetView> findEnrichmentTargets(List<PlaceId> placeIds) {
        return findPlaceEnrichmentTargets.execute(placeIds);
    }

    public PlaceEnrichmentResultView applyPlaceEnrichment(PlaceEnrichmentCommand command) {
        return applyPlaceEnrichment.execute(command);
    }

    public int applyHeuristicCategories(List<HeuristicCategoryCommand> commands) {
        return applyHeuristicCategories.execute(commands);
    }
}
