package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.application.InMemoryAtlasStore.MutablePlaceRecord;
import com.meanderatlas.atlas.domain.places.CanonicalPlaceMatchQuery;
import com.meanderatlas.atlas.domain.places.ExternalPlaceIds;
import com.meanderatlas.atlas.domain.places.ImportedPlaceInsert;
import com.meanderatlas.atlas.domain.places.MatchedPlace;
import com.meanderatlas.atlas.domain.places.PlaceClassificationData;
import com.meanderatlas.atlas.domain.places.PlaceImportRepository;
import com.meanderatlas.atlas.domain.places.PlaceMergeUpdate;
import com.meanderatlas.atlas.domain.places.PlaceOrigin;
import com.meanderatlas.ingestion.domain.enrichment.GeoDistance;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class FakePlaceImportRepository implements PlaceImportRepository {

    private final InMemoryAtlasStore store;

    public FakePlaceImportRepository(InMemoryAtlasStore store) {
        this.store = store;
    }

    @Override
    public Optional<MatchedPlace> findCanonicalMatch(
            UserId userId, CanonicalPlaceMatchQuery query) {
        String googlePlaceId = query.googlePlaceId();
        Long googleCid = query.googleCid();
        if (googlePlaceId != null) {
            Optional<MatchedPlace> byPlaceId =
                    store.places.values().stream()
                            .filter(p -> p.userId.equals(userId))
                            .filter(p -> googlePlaceId.equals(p.googlePlaceId))
                            .map(MutablePlaceRecord::toMatchedPlace)
                            .findFirst();
            if (byPlaceId.isPresent()) {
                return byPlaceId;
            }
        }
        if (googleCid != null) {
            Optional<MatchedPlace> byCid = findByGoogleCid(userId, googleCid);
            if (byCid.isPresent()) {
                return byCid;
            }
        }
        return store.places.values().stream()
                .filter(p -> p.userId.equals(userId))
                .filter(p ->
                        GeoDistance.metersBetween(p.coordinates, query.coordinates())
                                <= query.radiusMeters())
                .filter(p -> p.canonicalName.equalsIgnoreCase(query.canonicalName()))
                .map(MutablePlaceRecord::toMatchedPlace)
                .findFirst();
    }

    @Override
    public Optional<MatchedPlace> findByGoogleCid(UserId userId, long googleCid) {
        return store.places.values().stream()
                .filter(p -> p.userId.equals(userId))
                .filter(p -> Objects.equals(p.googleCid, googleCid))
                .map(MutablePlaceRecord::toMatchedPlace)
                .findFirst();
    }

    @Override
    public PlaceId insertImportedPlace(UserId userId, ImportedPlaceInsert insert) {
        PlaceOrigin origin = insert.origin();
        if (origin.coordSource() == CoordSource.GOOGLE_TEMP) {
            throw new IllegalArgumentException(
                    "GOOGLE_TEMP coordinates require explicit expiration TTL");
        }
        PlaceId id = PlaceId.random();
        ExternalPlaceIds externalIds = insert.externalIds();
        PlaceClassificationData classification = insert.classification();
        store.places.put(
                id,
                new MutablePlaceRecord(
                        id,
                        userId,
                        insert.canonicalName(),
                        origin.coordinates(),
                        origin.coordSource(),
                        externalIds.googlePlaceId(),
                        externalIds.googleCid(),
                        classification.category(),
                        classification.subcategory(),
                        classification.categorySource(),
                        insert.derivedRole(),
                        origin.fallbackCountryCode(),
                        origin.cityName()));
        return id;
    }

    public PlaceId insertImportedPlace(
            UserId userId,
            String canonicalName,
            GeoPoint coordinates,
            CoordSource coordSource,
            @Nullable String googlePlaceId,
            @Nullable Long googleCid,
            PlaceCategory category,
            @Nullable String subcategory,
            CategorySource categorySource,
            DerivedRole derivedRole,
            @Nullable String fallbackCountryCode,
            @Nullable String cityName) {
        return insertImportedPlace(
                userId,
                new ImportedPlaceInsert(
                        canonicalName,
                        new PlaceOrigin(coordinates, coordSource, fallbackCountryCode, cityName),
                        new ExternalPlaceIds(googlePlaceId, googleCid),
                        new PlaceClassificationData(category, subcategory, categorySource),
                        derivedRole));
    }

    @Override
    public void updatePlaceAfterMerge(UserId userId, PlaceMergeUpdate update) {
        MutablePlaceRecord record = store.place(update.placeId());
        record.derivedRole = update.derivedRole();
        if (update.upgradedCoordinates() != null && update.upgradedCoordSource() != null) {
            record.coordinates = update.upgradedCoordinates();
            record.coordSource = update.upgradedCoordSource();
            if (update.fallbackCountryCode() != null) {
                record.countryCode = update.fallbackCountryCode();
            }
        }
        PlaceClassificationData classification = update.upgradedClassification();
        if (classification != null) {
            record.category = classification.category();
            record.subcategory = classification.subcategory();
            record.categorySource = classification.categorySource();
        }
        ExternalPlaceIds backfillIds = update.backfillIds();
        if (record.googlePlaceId == null && backfillIds.googlePlaceId() != null) {
            record.googlePlaceId = backfillIds.googlePlaceId();
        }
        if (record.googleCid == null && backfillIds.googleCid() != null) {
            record.googleCid = backfillIds.googleCid();
        }
        if (record.countryCode == null && update.fallbackCountryCode() != null) {
            record.countryCode = update.fallbackCountryCode();
        }
    }
}
