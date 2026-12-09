package com.meanderatlas.ingestion.application;

import com.meanderatlas.ingestion.domain.source.DiscoveredImportFile;
import com.meanderatlas.ingestion.domain.source.GoogleAccountImportSource;
import com.meanderatlas.ingestion.domain.source.NewImportRecord;
import com.meanderatlas.ingestion.domain.takeout.ParsedReview;
import com.meanderatlas.ingestion.domain.takeout.ParsedSavedCsvRow;
import com.meanderatlas.ingestion.domain.takeout.ParsedSavedPlace;
import com.meanderatlas.ingestion.domain.takeout.TakeoutCsvParser;
import com.meanderatlas.ingestion.domain.takeout.TakeoutGeoJsonParser;
import com.meanderatlas.ingestion.domain.timeline.ParsedTimelineVisit;
import com.meanderatlas.ingestion.domain.timeline.TimelineParser;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.TextValues;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

final class LocalAccountFileParser {

    private static final String JSON_EXTENSION = ".json";
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private LocalAccountFileParser() {}

    static ParsedAccount parse(GoogleAccountImportSource account) {
        List<NewImportRecord> records = new ArrayList<>();
        List<ParsedPlaceItem> items = new ArrayList<>();
        List<ParsedTimelineVisit> timelineVisits = new ArrayList<>();
        account.files().forEach(file -> parseSingleFile(file, records, items, timelineVisits));
        return new ParsedAccount(
                account, List.copyOf(records), List.copyOf(items), List.copyOf(timelineVisits));
    }

    private static void parseSingleFile(
            DiscoveredImportFile file,
            List<NewImportRecord> records,
            List<ParsedPlaceItem> items,
            List<ParsedTimelineVisit> timelineVisits) {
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

    record ParsedAccount(
            GoogleAccountImportSource source,
            List<NewImportRecord> records,
            List<ParsedPlaceItem> items,
            List<ParsedTimelineVisit> timelineVisits) {}

    record ParsedPlaceItem(
            UUID recordId,
            ImportedPlaceDraft draft,
            @Nullable GeoPoint exactCoordinates,
            @Nullable String countryCode,
            boolean isCsv) {}
}
