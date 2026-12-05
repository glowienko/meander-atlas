package com.meanderatlas.ingestion.application;

import com.meanderatlas.atlas.AtlasFacade;
import com.meanderatlas.atlas.AtlasPlaceFilterQuery;
import com.meanderatlas.atlas.AtlasPlaceView;
import com.meanderatlas.atlas.HeuristicCategoryCommand;
import com.meanderatlas.atlas.PlaceMembershipView;
import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.ingestion.domain.classification.PlaceCategoryClassifier;
import com.meanderatlas.ingestion.domain.classification.PlaceClassification;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class BackfillHeuristicCategories {

    private static final Logger LOG = LoggerFactory.getLogger(BackfillHeuristicCategories.class);
    private static final AtlasPlaceFilterQuery UNCATEGORIZED_QUERY =
            new AtlasPlaceFilterQuery(
                    null,
                    null,
                    null,
                    List.of(PlaceCategory.UNCATEGORIZED),
                    List.of(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);

    private final AtlasFacade atlasFacade;

    public BackfillHeuristicCategories(AtlasFacade atlasFacade) {
        this.atlasFacade = atlasFacade;
    }

    public int execute() {
        List<HeuristicCategoryCommand> updates =
                atlasFacade.places(UNCATEGORIZED_QUERY).places().stream()
                        .filter(place -> place.categorySource() == CategorySource.HEURISTIC)
                        .map(BackfillHeuristicCategories::reclassify)
                        .flatMap(Optional::stream)
                        .toList();
        if (updates.isEmpty()) {
            return 0;
        }
        int updated = atlasFacade.applyHeuristicCategories(updates);
        if (updated > 0) {
            LOG.info("Backfilled heuristic categories for {} uncategorized places", updated);
        }
        return updated;
    }

    private static Optional<HeuristicCategoryCommand> reclassify(AtlasPlaceView place) {
        String notes =
                Stream.concat(
                                Stream.of(place.personalNote()),
                                place.memberships().stream().map(PlaceMembershipView::note))
                        .map(TextNormalizer::trimToNull)
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining(" "));
        String tags =
                place.memberships().stream()
                        .map(PlaceMembershipView::tags)
                        .map(TextNormalizer::trimToNull)
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining(" "));
        PlaceClassification classified =
                PlaceCategoryClassifier.classify(place.canonicalName(), notes, tags);
        if (classified.category() == PlaceCategory.UNCATEGORIZED) {
            return Optional.empty();
        }
        return Optional.of(
                new HeuristicCategoryCommand(
                        new PlaceId(place.id()), classified.category(), classified.subcategory()));
    }
}
