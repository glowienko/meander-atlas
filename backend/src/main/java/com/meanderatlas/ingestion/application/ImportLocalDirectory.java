package com.meanderatlas.ingestion.application;

import com.meanderatlas.atlas.AtlasFacade;
import com.meanderatlas.atlas.TimelineReconciliationOutcome;
import com.meanderatlas.atlas.TimelineVisitSignal;
import com.meanderatlas.atlas.UpsertedPlaceView;
import com.meanderatlas.ingestion.AccountImportSummaryView;
import com.meanderatlas.ingestion.LocalImportSummaryView;
import com.meanderatlas.ingestion.application.ImportedPlaceResolver.Resolution;
import com.meanderatlas.ingestion.domain.source.DiscoveredImportFile;
import com.meanderatlas.ingestion.domain.source.EnrichmentJobRepository;
import com.meanderatlas.ingestion.domain.source.GoogleAccountImportSource;
import com.meanderatlas.ingestion.domain.source.ImportRepository;
import com.meanderatlas.ingestion.domain.source.NewImportRecord;
import com.meanderatlas.ingestion.domain.source.NewResolutionJob;
import com.meanderatlas.ingestion.domain.source.TripImportSourcePort;
import com.meanderatlas.ingestion.domain.takeout.ParsedReview;
import com.meanderatlas.ingestion.domain.takeout.ParsedSavedCsvRow;
import com.meanderatlas.ingestion.domain.takeout.ParsedSavedPlace;
import com.meanderatlas.ingestion.domain.takeout.TakeoutCsvParser;
import com.meanderatlas.ingestion.domain.takeout.TakeoutGeoJsonParser;
import com.meanderatlas.ingestion.domain.timeline.ParsedTimelineVisit;
import com.meanderatlas.ingestion.domain.timeline.TimelineParser;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.CurrentUserProvider;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.TextValues;
import com.meanderatlas.shared.UserId;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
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
import tools.jackson.databind.json.JsonMapper;

@Service
public class ImportLocalDirectory {

    private static final Logger LOG = LoggerFactory.getLogger(ImportLocalDirectory.class);
    private static final String SOURCE_TYPE_LOCAL = "LOCAL_DIRECTORY";
    private static final String JSON_EXTENSION = ".json";
    private static final long MIN_TIMELINE_VISIT_MINUTES = 5;
    private static final double MIN_TIMELINE_VISIT_PROBABILITY = 0.5;
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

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
        List<ParsedAccount> activeAccounts =
                accounts.stream()
                        .filter(account ->
                                force
                                        || !importRepository.hasCompletedBatch(
                                                userId,
                                                account.googleAccount(),
                                                account.contentSha256()))
                        .map(ImportLocalDirectory::parseAccountFiles)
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
            UserId userId, List<ParsedAccount> accounts) {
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

    private AccountImportState runUpsertPass(UserId userId, ParsedAccount account) {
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

    private UpsertedPlaceView upsertExact(ParsedPlaceItem item) {
        return atlasFacade.upsertImportedPlace(
                item.draft()
                        .toUpsertCommand(
                                Objects.requireNonNull(item.exactCoordinates()),
                                CoordSource.TAKEOUT,
                                item.countryCode(),
                                null));
    }

    private AccountImportState resolvePendingItems(UserId userId, AccountImportState state) {
        List<ParsedPlaceItem> pendingItems =
                state.account().items().stream()
                        .filter(item -> item.exactCoordinates() == null)
                        .sorted(Comparator.comparing(ParsedPlaceItem::isCsv))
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
        ParsedAccount account = state.account();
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

    private static ImportedPlaceDraft savedDraft(String listName, ParsedSavedPlace place) {
        return ImportedPlaceDraft.saved(
                place.name(),
                place.googleMapsUrl(),
                ImportedPlaceDraft.cidBits(place.googleCid()),
                listName,
                place.listKind(),
                place.comment(),
                null,
                place.savedAt());
    }

    private static ImportedPlaceDraft csvDraft(ParsedSavedCsvRow row) {
        return ImportedPlaceDraft.saved(
                row.title(),
                row.url(),
                ImportedPlaceDraft.cidBits(row.googleCid()),
                row.listName(),
                row.listKind(),
                row.note(),
                row.tags(),
                null);
    }

    private static ImportedPlaceDraft reviewDraft(ParsedReview review) {
        return ImportedPlaceDraft.review(
                review.name(),
                review.reviewText(),
                review.googleMapsUrl(),
                ImportedPlaceDraft.cidBits(review.googleCid()),
                review.reviewedAt());
    }

    private static ParsedAccount parseAccountFiles(GoogleAccountImportSource account) {
        Stream.Builder<NewImportRecord> records = Stream.builder();
        Stream.Builder<ParsedPlaceItem> items = Stream.builder();
        Stream.Builder<ParsedTimelineVisit> timelineVisits = Stream.builder();
        account.files().forEach(file -> parseSingleFile(file, records, items, timelineVisits));
        return new ParsedAccount(
                account,
                records.build().toList(),
                items.build().toList(),
                timelineVisits.build().toList());
    }

    private static void parseSingleFile(
            DiscoveredImportFile file,
            Stream.Builder<NewImportRecord> records,
            Stream.Builder<ParsedPlaceItem> items,
            Stream.Builder<ParsedTimelineVisit> timelineVisits) {
        try {
            switch (file.kind()) {
                case STARRED_GEOJSON -> {
                    String listName = deriveListName(file.absolutePath());
                    TakeoutGeoJsonParser.parseSavedPlaces(file.absolutePath())
                            .forEach(place -> {
                                NewImportRecord record =
                                        toSavedPlaceRecord(file.relativePath(), place);
                                records.add(record);
                                items.add(
                                        new ParsedPlaceItem(
                                                record.id(),
                                                savedDraft(listName, place),
                                                place.coordinates(),
                                                place.countryCode(),
                                                false));
                            });
                }
                case REVIEW_GEOJSON ->
                        TakeoutGeoJsonParser.parseReviews(file.absolutePath())
                                .forEach(review -> {
                                    NewImportRecord record =
                                            toReviewRecord(file.relativePath(), review);
                                    records.add(record);
                                    items.add(
                                            new ParsedPlaceItem(
                                                    record.id(),
                                                    reviewDraft(review),
                                                    review.coordinates(),
                                                    review.countryCode(),
                                                    false));
                                });
                case SAVED_CSV ->
                        TakeoutCsvParser.parse(file.absolutePath())
                                .forEach(row -> {
                                    NewImportRecord record = toCsvRecord(file.relativePath(), row);
                                    records.add(record);
                                    items.add(
                                            new ParsedPlaceItem(
                                                    record.id(), csvDraft(row), null, null, true));
                                });
                case TIMELINE_JSON ->
                        TimelineParser.parse(file.absolutePath())
                                .forEach(visit -> {
                                    records.add(toTimelineRecord(file.relativePath(), visit));
                                    timelineVisits.add(visit);
                                });
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(
                    "Failed to parse import file: " + file.absolutePath(), ex);
        }
    }

    private static NewImportRecord toSavedPlaceRecord(String sourceFile, ParsedSavedPlace place) {
        return NewImportRecord.starredGeoJson(
                sourceFile,
                place.name(),
                place.googleMapsUrl(),
                ImportedPlaceDraft.cidBits(place.googleCid()),
                place.coordinates(),
                place.savedAt(),
                toJson(place));
    }

    private static NewImportRecord toReviewRecord(String sourceFile, ParsedReview review) {
        return NewImportRecord.reviewGeoJson(
                sourceFile,
                review.name(),
                review.googleMapsUrl(),
                ImportedPlaceDraft.cidBits(review.googleCid()),
                review.coordinates(),
                review.reviewedAt(),
                toJson(review));
    }

    private static NewImportRecord toCsvRecord(String sourceFile, ParsedSavedCsvRow row) {
        return NewImportRecord.savedCsv(
                sourceFile,
                row.title(),
                row.url(),
                ImportedPlaceDraft.cidBits(row.googleCid()),
                toJson(row));
    }

    private static NewImportRecord toTimelineRecord(String sourceFile, ParsedTimelineVisit visit) {
        return NewImportRecord.timelineVisit(
                sourceFile,
                visit.googlePlaceId(),
                visit.coordinates(),
                visit.startTime(),
                toJson(visit));
    }

    private static String toJson(Object value) {
        return JSON_MAPPER.writeValueAsString(value);
    }

    private static String deriveListName(Path path) {
        Path fileName = path.getFileName();
        if (fileName == null) {
            return ImportedPlaceDraft.LIST_NAME_SAVED_DEFAULT;
        }
        String normalized =
                TextValues.trimToNull(
                        TextValues.stripSuffixIgnoreCase(fileName.toString(), JSON_EXTENSION));
        return normalized != null ? normalized : ImportedPlaceDraft.LIST_NAME_SAVED_DEFAULT;
    }

    private static int countOutcome(
            List<TimelineReconciliationOutcome> outcomes, TimelineReconciliationOutcome target) {
        return (int) outcomes.stream().filter(outcome -> outcome == target).count();
    }

    private record ParsedAccount(
            GoogleAccountImportSource source,
            List<NewImportRecord> records,
            List<ParsedPlaceItem> items,
            List<ParsedTimelineVisit> timelineVisits) {}

    private record ParsedPlaceItem(
            UUID recordId,
            ImportedPlaceDraft draft,
            @Nullable GeoPoint exactCoordinates,
            @Nullable String countryCode,
            boolean isCsv) {}

    private record AccountImportState(
            ParsedAccount account,
            UUID batchId,
            ImportCounts counts,
            List<PlaceId> touchedPlaceIds) {}

    private record ResolvedPlaceItem(ParsedPlaceItem item, @Nullable Resolution resolution) {}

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
