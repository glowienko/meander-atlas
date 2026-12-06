package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.AttachCsvMembershipCommand;
import com.meanderatlas.atlas.application.ImportedPlaceMerger.ExistingPlaceMerge;
import com.meanderatlas.atlas.application.ImportedPlaceMerger.InitialVisitDetails;
import com.meanderatlas.atlas.application.ImportedPlaceMerger.MembershipDetails;
import com.meanderatlas.atlas.domain.places.PlaceImportRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AttachCsvMembershipByCid {

    private final PlaceImportRepository importRepository;
    private final CurrentUserProvider currentUserProvider;
    private final ImportedPlaceMerger placeMerger;

    public AttachCsvMembershipByCid(
            PlaceImportRepository importRepository,
            CurrentUserProvider currentUserProvider,
            ImportedPlaceMerger placeMerger) {
        this.importRepository = importRepository;
        this.currentUserProvider = currentUserProvider;
        this.placeMerger = placeMerger;
    }

    @Transactional
    public Optional<PlaceId> execute(AttachCsvMembershipCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        UserId userId = currentUserProvider.currentUserId();
        MembershipDetails membership = MembershipDetails.from(command);
        InitialVisitDetails initialVisit = InitialVisitDetails.from(command);

        return importRepository
                .findByGoogleCid(userId, command.googleCid())
                .map(matched -> {
                    placeMerger.mergeIntoExisting(
                            userId,
                            ExistingPlaceMerge.forCsvAttach(
                                    matched, command, membership, initialVisit));
                    return matched.id();
                });
    }
}
