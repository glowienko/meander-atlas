package com.meanderatlas.ingestion.application;

import com.meanderatlas.atlas.AtlasFacade;
import com.meanderatlas.atlas.TimelineReconciliationOutcome;
import com.meanderatlas.atlas.TimelineVisitSignal;
import com.meanderatlas.atlas.UpsertedPlaceView;
import com.meanderatlas.ingestion.AccountImportSummaryView;
import com.meanderatlas.ingestion.LocalImportSummaryView;
import com.meanderatlas.ingestion.application.ImportedPlaceResolver.Resolution;
import com.meanderatlas.ingestion.domain.source.EnrichmentJobRepository;
import com.meanderatlas.ingestion.domain.source.GoogleAccountImportSource;
import com.meanderatlas.ingestion.domain.source.ImportRepository;
import com.meanderatlas.ingestion.domain.source.NewResolutionJob;
import com.meanderatlas.ingestion.domain.source.TripImportSourcePort;
import com.meanderatlas.ingestion.domain.timeline.ParsedTimelineVisit;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
public class ImportLocalDirectory {

    private static final Logger LOG = LoggerFactory.getLogger(ImportLocalDirectory.class);
    private static final String SOURCE_TYPE_LOCAL = "LOCAL_DIRECTORY";
    private static final long MIN_TIMELINE_VISIT_MINUTES = 5;
    private static final double MIN_TIMELINE_VISIT_PROBABILITY = 0.5;

    private final TripImportSourcePort importSourcePort;
    private final ImportRepository importRepository;
    private final EnrichmentJobRepository enrichmentJobRepository;
    private final AtlasFacade atlasFacade;
    private final CurrentUserProvider currentUserProvider;
    private final TransactionOperations transactionOperations;
    private final RunEnrichmentBatch runEnrichmentBatch;
    private final ImportedPlaceResolver resolver;

    public ImportLocalDirectory(
            TripImportSourcePort importSourcePort,
            ImportRepository importRepository,
            EnrichmentJobRepository enrichmentJobRepository,
            AtlasFacade atlasFacade,
            CurrentUserProvider currentUserProvider,
            TransactionOperations transactionOperations,
            RunEnrichmentBatch runEnrichmentBatch,
            ImportedPlaceResolver resolver) {
        this.importSourcePort = importSourcePort;
        this.importRepository = importRepository;
        this.enrichmentJobRepository = enrichmentJobRepository;
        this.atlasFacade = atlasFacade;
        this.currentUserProvider = currentUserProvider;
        this.transactionOperations = transactionOperations;
        this.runEnrichmentBatch = runEnrichmentBatch;
        this.resolver = resolver;
    }

    public LocalImportSummaryView execute(@Nullable String googleAccountFilter, boolean force) {
        UserId userId = currentUserProvider.currentUserId();
        List<GoogleAccountImportSource> accounts =
                importSourcePort.discoverAccounts(googleAccountFilter);
        List<LocalAccountFileParser.ParsedAccount> activeAccounts =
                accounts.stream()
                        .filter(account ->
                                force
                                        || !importRepository.hasCompletedBatch(
                                                userId,
                                                account.googleAccount(),
                                                account.contentSha256()))
                        .map(LocalAccountFileParser::parse)
                        .toList();

        Map<String, AccountImportSummaryView> importedByAccount =
                activeAccounts.isEmpty()
                        ? Map.of()
                        : Objects.requireNonNull(
                                transactionOperations.execute(
                                        _ -> executeImport(userId, activeAccounts)));

        List<AccountImportSummaryView> accountSummaries =
                accounts.stream()
                        .map(account ->
                                importedByAccount.getOrDefault(
                                        account.googleAccount(),
                                        AccountImportSummaryView.skipped(
                                                account.googleAccount(),
                                                account.contentSha256(),
                                                account.files().size())))
                        .toList();

        LocalImportSummaryView summary = LocalImportSummaryView.fromAccounts(accountSummaries);
        if (!activeAccounts.isEmpty()) {
            runEnrichmentBatch.startBackgroundDrainIfEnabled();
        }
        LOG.info(
                "Local import finished (accounts={}, created={}, merged={}, csvCidMatched={}, queuedLookup={}, timelineMatched={}, timelineTriage={}, timelineUnmatched={}, timelineSkipped={})",
                summary.accounts().size(),
                summary.totalPlacesCreated(),
                summary.totalPlacesMerged(),
                summary.totalCsvCidMatched(),
                summary.totalQueuedResolutionJobs(),
                summary.totalTimelineMatchedVisited(),
                summary.totalTimelineMarkedTriage(),
                summary.totalTimelineUnmatched(),
                summary.totalTimelineSkippedVisits());
        return summary;
    }

    private Map<String, AccountImportSummaryView> executeImport(
            UserId userId, List<LocalAccountFileParser.ParsedAccount> accounts) {
        List<AccountImportState> upserted =
                accounts.stream().map(account -> runUpsertPass(userId, account)).toList();

        List<AccountImportState> reconciled =
                upserted.stream().map(state -> resolvePendingItems(userId, state)).toList();

        List<PlaceId> touchedPlaceIds =
                reconciled.stream()
                        .flatMap(state -> state.touchedPlaceIds().stream())
                        .distinct()
                        .toList();
        enrichmentJobRepository.enqueueOpenCatalogEnrichments(
                userId, atlasFacade.findPlaceIdsNeedingEnrichment(touchedPlaceIds));

        return reconciled.stream()
                .map(this::finalizeAccount)
                .collect(
                        Collectors.toUnmodifiableMap(
                                AccountImportSummaryView::googleAccount, Function.identity()));
    }

    private AccountImportState runUpsertPass(
            UserId userId, LocalAccountFileParser.ParsedAccount account) {
        UUID batchId =
                importRepository.startOrRestartBatch(
                        userId,
                        account.source().googleAccount(),
                        account.source().contentSha256(),
                        SOURCE_TYPE_LOCAL);
        importRepository.insertRecords(
                batchId, userId, account.source().googleAccount(), account.records());

        List<UpsertedPlaceView> upserted =
                account.items().stream()
                        .filter(item -> item.exactCoordinates() != null)
                        .map(this::upsertExact)
                        .toList();
        ImportCounts counts =
                upserted.stream()
                        .reduce(ImportCounts.ZERO, ImportCounts::withUpsert, ImportCounts::plus);
        List<PlaceId> touchedPlaceIds = upserted.stream().map(UpsertedPlaceView::placeId).toList();
        return new AccountImportState(account, batchId, counts, touchedPlaceIds);
    }

    private UpsertedPlaceView upsertExact(LocalAccountFileParser.ParsedPlaceItem item) {
        return atlasFacade.upsertImportedPlace(
                item.draft()
                        .toUpsertCommand(
                                Objects.requireNonNull(item.exactCoordinates()),
                                CoordSource.TAKEOUT,
                                item.countryCode(),
                                null));
    }

    private AccountImportState resolvePendingItems(UserId userId, AccountImportState state) {
        List<LocalAccountFileParser.ParsedPlaceItem> pendingItems =
                state.account().items().stream()
                        .filter(item -> item.exactCoordinates() == null)
                        .sorted(Comparator.comparing(LocalAccountFileParser.ParsedPlaceItem::isCsv))
                        .toList();
        List<ResolvedPlaceItem> resolved =
                pendingItems.stream()
                        .map(item ->
                                new ResolvedPlaceItem(
                                        item, resolver.resolve(item.draft()).orElse(null)))
                        .toList();
        List<NewResolutionJob> pendingJobs =
                resolved.stream()
                        .filter(item -> item.resolution() == null)
                        .map(item ->
                                new NewResolutionJob(UUID.randomUUID(), item.item().recordId()))
                        .toList();
        importRepository.enqueueCoordinateLookups(userId, pendingJobs);

        ImportCounts resolvedCounts =
                resolved.stream()
                        .filter(item -> item.resolution() != null)
                        .reduce(
                                ImportCounts.ZERO,
                                (acc, item) ->
                                        acc.withResolution(
                                                Objects.requireNonNull(item.resolution()),
                                                item.item().isCsv()),
                                ImportCounts::plus)
                        .withQueuedJobs(pendingJobs.size());
        List<PlaceId> resolvedPlaceIds =
                resolved.stream()
                        .map(ResolvedPlaceItem::resolution)
                        .filter(Objects::nonNull)
                        .map(Resolution::placeId)
                        .toList();
        return new AccountImportState(
                state.account(),
                state.batchId(),
                state.counts().plus(resolvedCounts),
                Stream.concat(state.touchedPlaceIds().stream(), resolvedPlaceIds.stream())
                        .toList());
    }

    private AccountImportSummaryView finalizeAccount(AccountImportState state) {
        LocalAccountFileParser.ParsedAccount account = state.account();
        List<ParsedTimelineVisit> autoReconciledVisits =
                account.timelineVisits().stream()
                        .filter(ImportLocalDirectory::shouldAutoReconcile)
                        .toList();
        int skippedVisits = account.timelineVisits().size() - autoReconciledVisits.size();
        List<TimelineReconciliationOutcome> timelineOutcomes =
                autoReconciledVisits.stream()
                        .sorted(
                                Comparator.comparing(
                                        ParsedTimelineVisit::startTime,
                                        Comparator.nullsLast(Comparator.naturalOrder())))
                        .map(visit ->
                                atlasFacade.reconcileTimelineVisit(
                                        new TimelineVisitSignal(
                                                visit.googlePlaceId(),
                                                visit.coordinates(),
                                                visit.startTime())))
                        .toList();

        importRepository.markBatchCompleted(state.batchId(), account.records().size());

        ImportCounts counts = state.counts();
        return new AccountImportSummaryView(
                account.source().googleAccount(),
                account.source().contentSha256(),
                false,
                account.source().files().size(),
                account.records().size(),
                counts.created(),
                counts.merged() + counts.coordlessReviewsMatched(),
                counts.csvCidMatched(),
                counts.queuedJobs(),
                countOutcome(timelineOutcomes, TimelineReconciliationOutcome.MATCHED_VISITED),
                countOutcome(timelineOutcomes, TimelineReconciliationOutcome.MARKED_NEEDS_TRIAGE),
                countOutcome(timelineOutcomes, TimelineReconciliationOutcome.UNMATCHED),
                skippedVisits);
    }

    private static boolean shouldAutoReconcile(ParsedTimelineVisit visit) {
        long durationMinutes = Duration.between(visit.startTime(), visit.endTime()).toMinutes();
        boolean hasDwellTime = durationMinutes >= MIN_TIMELINE_VISIT_MINUTES;
        boolean hasConfidence =
                visit.visitProbability() == null
                        || visit.visitProbability() >= MIN_TIMELINE_VISIT_PROBABILITY;
        return hasDwellTime && hasConfidence;
    }

    private static int countOutcome(
            List<TimelineReconciliationOutcome> outcomes, TimelineReconciliationOutcome target) {
        return (int) outcomes.stream().filter(outcome -> outcome == target).count();
    }

    private record AccountImportState(
            LocalAccountFileParser.ParsedAccount account,
            UUID batchId,
            ImportCounts counts,
            List<PlaceId> touchedPlaceIds) {}

    private record ResolvedPlaceItem(
            LocalAccountFileParser.ParsedPlaceItem item, @Nullable Resolution resolution) {}

    private record ImportCounts(
            int created,
            int merged,
            int csvCidMatched,
            int coordlessReviewsMatched,
            int queuedJobs) {

        private static final ImportCounts ZERO = new ImportCounts(0, 0, 0, 0, 0);

        ImportCounts withUpsert(UpsertedPlaceView place) {
            return place.created()
                    ? new ImportCounts(
                            created + 1, merged, csvCidMatched, coordlessReviewsMatched, queuedJobs)
                    : new ImportCounts(
                            created,
                            merged + 1,
                            csvCidMatched,
                            coordlessReviewsMatched,
                            queuedJobs);
        }

        ImportCounts withResolution(Resolution resolution, boolean csv) {
            return switch (resolution) {
                case Resolution.CidMatched _ ->
                        csv
                                ? new ImportCounts(
                                        created,
                                        merged,
                                        csvCidMatched + 1,
                                        coordlessReviewsMatched,
                                        queuedJobs)
                                : new ImportCounts(
                                        created,
                                        merged,
                                        csvCidMatched,
                                        coordlessReviewsMatched + 1,
                                        queuedJobs);
                case Resolution.Materialized materialized ->
                        materialized.place().created()
                                ? new ImportCounts(
                                        created + 1,
                                        merged,
                                        csvCidMatched,
                                        coordlessReviewsMatched,
                                        queuedJobs)
                                : new ImportCounts(
                                        created,
                                        merged + 1,
                                        csvCidMatched,
                                        coordlessReviewsMatched,
                                        queuedJobs);
            };
        }

        ImportCounts withQueuedJobs(int added) {
            return new ImportCounts(
                    created, merged, csvCidMatched, coordlessReviewsMatched, queuedJobs + added);
        }

        ImportCounts plus(ImportCounts other) {
            return new ImportCounts(
                    created + other.created,
                    merged + other.merged,
                    csvCidMatched + other.csvCidMatched,
                    coordlessReviewsMatched + other.coordlessReviewsMatched,
                    queuedJobs + other.queuedJobs);
        }
    }
}
