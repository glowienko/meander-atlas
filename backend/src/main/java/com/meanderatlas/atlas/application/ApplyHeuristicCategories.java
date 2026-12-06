package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.HeuristicCategoryCommand;
import com.meanderatlas.atlas.domain.places.HeuristicCategoryUpdate;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceCategory;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApplyHeuristicCategories {

    private final PlaceEnrichmentRepository enrichmentRepository;
    private final CurrentUserProvider currentUserProvider;

    public ApplyHeuristicCategories(
            PlaceEnrichmentRepository enrichmentRepository,
            CurrentUserProvider currentUserProvider) {
        this.enrichmentRepository = enrichmentRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public int execute(List<HeuristicCategoryCommand> commands) {
        List<HeuristicCategoryUpdate> updates =
                commands.stream()
                        .filter(command -> command.category() != PlaceCategory.UNCATEGORIZED)
                        .map(command ->
                                new HeuristicCategoryUpdate(
                                        command.placeId(),
                                        command.category(),
                                        command.subcategory()))
                        .toList();
        if (updates.isEmpty()) {
            return 0;
        }
        return enrichmentRepository.updateHeuristicCategories(
                currentUserProvider.currentUserId(), updates);
    }
}
