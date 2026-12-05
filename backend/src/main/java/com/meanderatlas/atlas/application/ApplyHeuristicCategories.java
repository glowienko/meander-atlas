package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.HeuristicCategoryCommand;
import com.meanderatlas.atlas.domain.places.AtlasPlaceRepository;
import com.meanderatlas.atlas.domain.places.HeuristicCategoryUpdate;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceCategory;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApplyHeuristicCategories {

    private final AtlasPlaceRepository placeRepository;
    private final CurrentUserProvider currentUserProvider;

    public ApplyHeuristicCategories(
            AtlasPlaceRepository placeRepository, CurrentUserProvider currentUserProvider) {
        this.placeRepository = placeRepository;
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
        return placeRepository.updateHeuristicCategories(
                currentUserProvider.currentUserId(), updates);
    }
}
