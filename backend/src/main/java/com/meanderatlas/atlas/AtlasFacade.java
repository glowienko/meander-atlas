package com.meanderatlas.atlas;

import com.meanderatlas.atlas.application.ImportAtlasPlace;
import com.meanderatlas.atlas.application.ManagePlaceEnrichment;
import com.meanderatlas.atlas.application.QueryAtlasPlaces;
import com.meanderatlas.atlas.application.ReconcileTimelineVisit;
import com.meanderatlas.shared.PlaceId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class AtlasFacade {

    private final QueryAtlasPlaces queryAtlasPlaces;
    private final ImportAtlasPlace importAtlasPlace;
    private final ReconcileTimelineVisit reconcileTimelineVisit;
    private final ManagePlaceEnrichment managePlaceEnrichment;

    public AtlasFacade(
            QueryAtlasPlaces queryAtlasPlaces,
            ImportAtlasPlace importAtlasPlace,
            ReconcileTimelineVisit reconcileTimelineVisit,
            ManagePlaceEnrichment managePlaceEnrichment) {
        this.queryAtlasPlaces = queryAtlasPlaces;
        this.importAtlasPlace = importAtlasPlace;
        this.reconcileTimelineVisit = reconcileTimelineVisit;
        this.managePlaceEnrichment = managePlaceEnrichment;
    }

    public AtlasPlacesResponse places(AtlasPlaceFilterQuery filter) {
        return queryAtlasPlaces.execute(filter);
    }

    public UpsertedPlaceView upsertImportedPlace(ImportedPlaceUpsertCommand command) {
        return importAtlasPlace.upsert(command);
    }

    public Optional<PlaceId> attachCsvMembershipByCid(AttachCsvMembershipCommand command) {
        return importAtlasPlace.attachCsv(command);
    }

    public TimelineReconciliationOutcome reconcileTimelineVisit(TimelineVisitSignal signal) {
        return reconcileTimelineVisit.execute(signal);
    }

    public List<PlaceId> findPlaceIdsNeedingEnrichment() {
        return managePlaceEnrichment.findIdsNeedingEnrichment(null);
    }

    public List<PlaceId> findPlaceIdsNeedingEnrichment(List<PlaceId> candidates) {
        return candidates.isEmpty()
                ? List.of()
                : managePlaceEnrichment.findIdsNeedingEnrichment(candidates);
    }

    public List<PlaceEnrichmentTargetView> findEnrichmentTargets(List<PlaceId> placeIds) {
        return managePlaceEnrichment.findTargets(placeIds);
    }

    public PlaceEnrichmentResultView applyPlaceEnrichment(PlaceEnrichmentCommand command) {
        return managePlaceEnrichment.applyEnrichment(command);
    }

    public int applyHeuristicCategories(List<HeuristicCategoryCommand> commands) {
        return managePlaceEnrichment.applyHeuristicCategories(commands);
    }
}
