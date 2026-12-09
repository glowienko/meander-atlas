package com.meanderatlas.atlas.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.atlas.ImportedMembership;
import com.meanderatlas.atlas.ImportedPlaceUpsertCommand;
import com.meanderatlas.atlas.InitialVisit;
import com.meanderatlas.atlas.UpsertedPlaceView;
import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.UserId;
import com.meanderatlas.shared.VisitSource;
import com.meanderatlas.shared.VisitStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ImportAtlasPlaceUpsertTest {

    private static final UserId USER_ID =
            new UserId(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void createsPlaceMergesByCidUpgradesUncategorizedAndPreservesManualEdits() {
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakePlaceImportRepository imports = new FakePlaceImportRepository(store);
        FakePlaceMembershipRepository memberships = new FakePlaceMembershipRepository(store);
        FakePlaceVisitStateRepository visitStates = new FakePlaceVisitStateRepository(store);
        ImportAtlasPlace useCase =
                new ImportAtlasPlace(imports, memberships, visitStates, () -> USER_ID);
        Instant savedAt = Instant.parse("2026-05-01T10:00:00Z");

        UpsertedPlaceView created =
                useCase.upsert(
                        upsertCommand(
                                "Grand Hotel",
                                new GeoPoint(50.05, 19.94),
                                CoordSource.TAKEOUT,
                                null,
                                555L,
                                PlaceCategory.UNCATEGORIZED,
                                null,
                                CategorySource.HEURISTIC,
                                " pl ",
                                "Krakow",
                                "Want to go",
                                ListKind.WANT_TO_GO,
                                null,
                                null,
                                "https://maps.google.com/?cid=555",
                                savedAt,
                                null,
                                null,
                                null));

        assertThat(created.created()).isTrue();
        assertThat(store.place(created.placeId()).countryCode).isEqualTo("PL");
        assertThat(store.place(created.placeId()).derivedRole).isEqualTo(DerivedRole.BACKLOG);
        assertThat(store.visitState(created.placeId()).status()).isEqualTo(VisitStatus.UNVISITED);

        Instant reviewAt = Instant.parse("2026-06-01T12:00:00Z");
        UpsertedPlaceView mergedStarredHotel =
                useCase.upsert(
                        upsertCommand(
                                "Grand Hotel",
                                new GeoPoint(50.05, 19.94),
                                CoordSource.TAKEOUT,
                                "ChIJ-grand-hotel",
                                555L,
                                PlaceCategory.HOTEL,
                                "hotel",
                                CategorySource.HEURISTIC,
                                "PL",
                                null,
                                "Starred",
                                ListKind.STARRED,
                                "Great lobby",
                                null,
                                "https://maps.google.com/?cid=555",
                                reviewAt,
                                VisitStatus.VISITED,
                                VisitSource.REVIEW,
                                reviewAt));

        assertThat(mergedStarredHotel.created()).isFalse();
        assertThat(mergedStarredHotel.placeId()).isEqualTo(created.placeId());
        var stored = store.place(created.placeId());
        assertThat(stored.category).isEqualTo(PlaceCategory.HOTEL);
        assertThat(stored.subcategory).isEqualTo("hotel");
        assertThat(stored.derivedRole).isEqualTo(DerivedRole.PREFERRED_HOTEL);
        assertThat(stored.googlePlaceId).isEqualTo("ChIJ-grand-hotel");
        assertThat(store.visitState(created.placeId()).status()).isEqualTo(VisitStatus.VISITED);
        assertThat(store.visitState(created.placeId()).visitCount()).isEqualTo(1);

        useCase.upsert(
                upsertCommand(
                        "Grand Hotel",
                        new GeoPoint(50.05, 19.94),
                        CoordSource.TAKEOUT,
                        "ChIJ-grand-hotel",
                        555L,
                        PlaceCategory.RESTAURANT,
                        "bistro",
                        CategorySource.HEURISTIC,
                        "PL",
                        null,
                        "Reviews",
                        ListKind.REVIEW,
                        "Second review import",
                        null,
                        null,
                        reviewAt,
                        VisitStatus.VISITED,
                        VisitSource.REVIEW,
                        reviewAt));

        assertThat(store.place(created.placeId()).category).isEqualTo(PlaceCategory.HOTEL);
        assertThat(store.visitState(created.placeId()).visitCount()).isEqualTo(1);

        visitStates.upsertVisitStates(
                List.of(
                        new PlaceVisitState(
                                created.placeId(),
                                USER_ID,
                                VisitStatus.UNVISITED,
                                VisitSource.MANUAL_SINGLE,
                                0,
                                null,
                                null)));
        useCase.upsert(
                upsertCommand(
                        "Grand Hotel",
                        new GeoPoint(50.05, 19.94),
                        CoordSource.TAKEOUT,
                        "ChIJ-grand-hotel",
                        555L,
                        PlaceCategory.HOTEL,
                        "hotel",
                        CategorySource.HEURISTIC,
                        "PL",
                        null,
                        "Reviews",
                        ListKind.REVIEW,
                        "Blocked by manual",
                        null,
                        null,
                        reviewAt,
                        VisitStatus.VISITED,
                        VisitSource.REVIEW,
                        reviewAt));

        assertThat(store.visitState(created.placeId()).status()).isEqualTo(VisitStatus.UNVISITED);
        assertThat(store.visitState(created.placeId()).source())
                .isEqualTo(VisitSource.MANUAL_SINGLE);
    }

    @Test
    void upgradesTakeoutS2ApproxCoordinatesToExactTakeoutOnMergeAndNeverDowngrades() {
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakePlaceImportRepository imports = new FakePlaceImportRepository(store);
        FakePlaceMembershipRepository memberships = new FakePlaceMembershipRepository(store);
        FakePlaceVisitStateRepository visitStates = new FakePlaceVisitStateRepository(store);
        ImportAtlasPlace useCase =
                new ImportAtlasPlace(imports, memberships, visitStates, () -> USER_ID);

        GeoPoint approxCoords = new GeoPoint(50.0500, 19.9300);
        GeoPoint exactCoords = new GeoPoint(50.0540, 19.9354);

        UpsertedPlaceView createdApprox =
                useCase.upsert(
                        upsertCommand(
                                "Wawel Castle",
                                approxCoords,
                                CoordSource.TAKEOUT_S2_APPROX,
                                null,
                                888L,
                                PlaceCategory.LANDMARK,
                                "castle",
                                CategorySource.HEURISTIC,
                                null,
                                null,
                                "Want to go",
                                ListKind.WANT_TO_GO,
                                null,
                                null,
                                "https://www.google.com/maps/place/Wawel/data=!4m2!3m1!1s0x47165b120455da67:0x378",
                                null,
                                null,
                                null,
                                null));

        assertThat(createdApprox.created()).isTrue();
        assertThat(store.place(createdApprox.placeId()).coordSource)
                .isEqualTo(CoordSource.TAKEOUT_S2_APPROX);
        assertThat(store.place(createdApprox.placeId()).coordinates).isEqualTo(approxCoords);

        UpsertedPlaceView upgradedExact =
                useCase.upsert(
                        upsertCommand(
                                "Wawel Castle",
                                exactCoords,
                                CoordSource.TAKEOUT,
                                "ChIJ-wawel",
                                888L,
                                PlaceCategory.LANDMARK,
                                "castle",
                                CategorySource.HEURISTIC,
                                "PL",
                                "Krakow",
                                "Starred",
                                ListKind.STARRED,
                                null,
                                null,
                                "http://maps.google.com/?cid=888",
                                null,
                                null,
                                null,
                                null));

        assertThat(upgradedExact.created()).isFalse();
        assertThat(upgradedExact.placeId()).isEqualTo(createdApprox.placeId());
        assertThat(store.place(createdApprox.placeId()).coordSource).isEqualTo(CoordSource.TAKEOUT);
        assertThat(store.place(createdApprox.placeId()).coordinates).isEqualTo(exactCoords);
        assertThat(store.place(createdApprox.placeId()).countryCode).isEqualTo("PL");

        useCase.upsert(
                upsertCommand(
                        "Wawel Castle",
                        new GeoPoint(50.01, 19.90),
                        CoordSource.TAKEOUT_S2_APPROX,
                        null,
                        888L,
                        PlaceCategory.LANDMARK,
                        "castle",
                        CategorySource.HEURISTIC,
                        null,
                        null,
                        "Favorites",
                        ListKind.FAVORITE,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null));

        assertThat(store.place(createdApprox.placeId()).coordSource).isEqualTo(CoordSource.TAKEOUT);
        assertThat(store.place(createdApprox.placeId()).coordinates).isEqualTo(exactCoords);
    }

    private static ImportedPlaceUpsertCommand upsertCommand(
            String canonicalName,
            GeoPoint coordinates,
            CoordSource coordSource,
            @Nullable String googlePlaceId,
            @Nullable Long googleCid,
            PlaceCategory category,
            @Nullable String subcategory,
            CategorySource categorySource,
            @Nullable String countryCode,
            @Nullable String cityName,
            String listName,
            ListKind listKind,
            @Nullable String note,
            @Nullable String tags,
            @Nullable String sourceUrl,
            @Nullable Instant savedAt,
            @Nullable VisitStatus visitStatus,
            @Nullable VisitSource visitSource,
            @Nullable Instant observedAt) {
        return new ImportedPlaceUpsertCommand(
                canonicalName,
                coordinates,
                coordSource,
                googlePlaceId,
                googleCid,
                category,
                subcategory,
                categorySource,
                countryCode,
                cityName,
                new ImportedMembership(listName, listKind, note, tags, sourceUrl, savedAt),
                InitialVisit.ofNullable(visitStatus, visitSource, observedAt));
    }
}
