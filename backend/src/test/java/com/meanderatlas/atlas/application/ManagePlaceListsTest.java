package com.meanderatlas.atlas.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meanderatlas.atlas.application.ManagePlaceLists.AssignMode;
import com.meanderatlas.atlas.application.ManagePlaceLists.BulkAssignCommand;
import com.meanderatlas.atlas.application.ManagePlaceLists.BulkAssignResult;
import com.meanderatlas.atlas.application.ManagePlaceLists.ListEntryInput;
import com.meanderatlas.atlas.application.ManagePlaceLists.PlaceListsResult;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ManagePlaceListsTest {

    private static final UserId USER_ID =
            new UserId(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void bulkAssignCreatesAddsAndMovesCustomListsWhilePreservingReviews() {
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakePlaceRepository places = new FakePlaceRepository(store);
        FakePlaceImportRepository imports = new FakePlaceImportRepository(store);
        FakePlaceMembershipRepository memberships = new FakePlaceMembershipRepository(store);
        PlaceId castleId = insertPlace(imports, "Wawel Castle", PlaceCategory.LANDMARK);
        PlaceId hotelId = insertPlace(imports, "Boutique Hotel", PlaceCategory.HOTEL);
        memberships.upsertMembership(
                USER_ID, castleId, "Want to go", ListKind.WANT_TO_GO, null, null, null, null);
        memberships.upsertMembership(
                USER_ID, castleId, "Reviews", ListKind.REVIEW, "Great!", null, null, null);
        memberships.upsertMembership(
                USER_ID, hotelId, "Want to go", ListKind.WANT_TO_GO, null, null, null, null);

        ManagePlaceLists useCase =
                new ManagePlaceLists(
                        places, memberships, (userId, preference) -> {}, () -> USER_ID);

        BulkAssignResult added =
                useCase.bulkAssign(
                        new BulkAssignCommand(
                                List.of(castleId.value(), hotelId.value(), castleId.value()),
                                "  Krakow Weekend  ",
                                ListKind.CUSTOM,
                                AssignMode.ADD,
                                null));
        assertThat(added.assignedCount()).isEqualTo(2);
        assertThat(added.removedCount()).isZero();
        assertThat(added.targetListName()).isEqualTo("Krakow Weekend");
        assertThat(added.listKind()).isEqualTo(ListKind.CUSTOM);
        assertThat(store.membershipsOf(castleId))
                .extracting("listName")
                .containsExactlyInAnyOrder("Want to go", "Reviews", "Krakow Weekend");

        BulkAssignResult downgraded =
                useCase.bulkAssign(
                        new BulkAssignCommand(
                                List.of(hotelId.value()),
                                "Want to go",
                                ListKind.CUSTOM,
                                AssignMode.ADD,
                                null));
        assertThat(downgraded.listKind()).isEqualTo(ListKind.CUSTOM);
        assertThat(store.membershipsOf(hotelId))
                .filteredOn(m -> m.listName().equals("Want to go"))
                .singleElement()
                .satisfies(m -> assertThat(m.listKind()).isEqualTo(ListKind.CUSTOM));

        BulkAssignResult moved =
                useCase.bulkAssign(
                        new BulkAssignCommand(
                                List.of(castleId.value(), hotelId.value()),
                                "Starred Stays",
                                ListKind.STARRED,
                                AssignMode.MOVE,
                                null));
        assertThat(moved.assignedCount()).isEqualTo(2);
        assertThat(moved.removedCount()).isEqualTo(4);
        assertThat(store.membershipsOf(castleId))
                .extracting("listName")
                .containsExactlyInAnyOrder("Reviews", "Starred Stays");
        assertThat(store.place(castleId).derivedRole).isEqualTo(DerivedRole.MUST_SEE);
        assertThat(store.place(hotelId).derivedRole).isEqualTo(DerivedRole.PREFERRED_HOTEL);
    }

    @Test
    void updatePlaceListsReplacesNonReviewMembershipsAndUpdatesDerivedRole() {
        InMemoryAtlasStore store = new InMemoryAtlasStore();
        FakePlaceRepository places = new FakePlaceRepository(store);
        FakePlaceImportRepository imports = new FakePlaceImportRepository(store);
        FakePlaceMembershipRepository memberships = new FakePlaceMembershipRepository(store);
        PlaceId placeId = insertPlace(imports, "Cafe Camelot", PlaceCategory.CAFE_BAR);
        memberships.upsertMembership(
                USER_ID, placeId, "Want to go", ListKind.WANT_TO_GO, null, null, null, null);
        memberships.upsertMembership(
                USER_ID, placeId, "Reviews", ListKind.REVIEW, "Nice", null, null, null);

        ManagePlaceLists useCase =
                new ManagePlaceLists(
                        places, memberships, (userId, preference) -> {}, () -> USER_ID);
        PlaceListsResult updated =
                useCase.updateLists(
                        placeId.value(),
                        List.of(
                                new ListEntryInput("Favorites", ListKind.FAVORITE),
                                new ListEntryInput("Favorites", ListKind.FAVORITE),
                                new ListEntryInput("Poland Cafes", ListKind.CUSTOM)));

        assertThat(updated.placeId()).isEqualTo(placeId.value());
        assertThat(updated.derivedRole()).isEqualTo(DerivedRole.FAVORITE);
        assertThat(updated.memberships())
                .extracting("listName")
                .containsExactlyInAnyOrder("Reviews", "Favorites", "Poland Cafes");

        PlaceListsResult downgraded =
                useCase.updateLists(
                        placeId.value(), List.of(new ListEntryInput("Favorites", ListKind.CUSTOM)));
        assertThat(downgraded.memberships())
                .filteredOn(m -> m.listName().equals("Favorites"))
                .singleElement()
                .satisfies(m -> assertThat(m.listKind()).isEqualTo(ListKind.CUSTOM));
        assertThat(downgraded.derivedRole()).isEqualTo(DerivedRole.BACKLOG);

        assertThatThrownBy(() -> useCase.updateLists(UUID.randomUUID(), List.of()))
                .isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() ->
                        useCase.updateLists(
                                placeId.value(),
                                List.of(new ListEntryInput("   ", ListKind.CUSTOM))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static PlaceId insertPlace(
            FakePlaceImportRepository imports, String name, PlaceCategory category) {
        return imports.insertImportedPlace(
                USER_ID,
                name,
                new GeoPoint(50.06, 19.94),
                CoordSource.TAKEOUT,
                null,
                null,
                category,
                null,
                CategorySource.HEURISTIC,
                DerivedRole.BACKLOG,
                "PL",
                "Krakow");
    }
}
