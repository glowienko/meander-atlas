package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.atlas.AtlasE2eSupport.SeededDataset;
import com.meanderatlas.atlas.adapter.web.dto.BulkVisitStatusRequest;
import com.meanderatlas.atlas.adapter.web.dto.BulkVisitStatusResultView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceCategoryStateView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceNoteStateView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceVisitStateView;
import com.meanderatlas.atlas.adapter.web.dto.RestoreVisitStatesRequest;
import com.meanderatlas.atlas.adapter.web.dto.RestoreVisitStatesResultView;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceCategoryRequest;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceNoteRequest;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceVisitStatusRequest;
import com.meanderatlas.atlas.adapter.web.dto.VisitStateSnapshotView;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.VisitSource;
import com.meanderatlas.shared.VisitStatus;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PlaceApiE2eTest implements PostgisContainer {

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @BeforeEach
    @AfterEach
    void cleanupTestRows() {
        AtlasE2eSupport.cleanupTestRows(jdbc);
    }

    @Test
    void queriesPlacesFiltersAndSupportsBulkVisitStatusWithUndo() {
        SeededDataset ids = AtlasE2eSupport.seedAtlasDataset(jdbc);
        RestClient client = AtlasE2eSupport.client(port);

        verifyPlaceFiltering(client, ids);
        verifyMultiSelectFilters(client);
        verifyAntimeridianBbox(client);
        verifyVisitStatusAndBulkUndo(client, ids);
        verifyErrorResponses(client, ids);
    }

    @Test
    void updatesPlaceCategoryManuallyAndPersistsAcrossQueries() {
        RestClient client = AtlasE2eSupport.client(port);
        UUID placeId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO places (
                    id, user_id, canonical_name, geom, coord_source,
                    category, category_source, derived_role, country_code
                )
                VALUES (
                    :id, :userId, 'Supermercado El Cotillo',
                    ST_SetSRID(ST_MakePoint(-14.010, 28.683), 4326),
                    'TAKEOUT', 'UNCATEGORIZED', 'HEURISTIC', 'BACKLOG', 'ES'
                )
                """,
                Map.of("id", placeId, "userId", AtlasE2eSupport.USER_ID));

        PlaceCategoryStateView updated =
                client.patch()
                        .uri("/api/v1/atlas/places/{id}/category", placeId)
                        .body(
                                new UpdatePlaceCategoryRequest(
                                        PlaceCategory.GROCERIES, "  supermarket  "))
                        .retrieve()
                        .body(PlaceCategoryStateView.class);
        assertThat(updated).isNotNull();
        assertThat(updated.placeId()).isEqualTo(placeId);
        assertThat(updated.category()).isEqualTo(PlaceCategory.GROCERIES);
        assertThat(updated.subcategory()).isEqualTo("supermarket");
        assertThat(updated.categorySource()).isEqualTo(CategorySource.MANUAL);

        PlaceCategoryStateView clearedSubcategory =
                client.patch()
                        .uri("/api/v1/atlas/places/{id}/category", placeId)
                        .body(new UpdatePlaceCategoryRequest(PlaceCategory.GROCERIES, "   "))
                        .retrieve()
                        .body(PlaceCategoryStateView.class);
        assertThat(clearedSubcategory).isNotNull();
        assertThat(clearedSubcategory.subcategory()).isNull();

        AtlasPlacesResponse filtered =
                client.get()
                        .uri("/api/v1/atlas/places?category=GROCERIES")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(filtered).isNotNull();
        assertThat(filtered.places()).hasSize(1);
        assertThat(filtered.places().getFirst().categorySource()).isEqualTo(CategorySource.MANUAL);

        assertThatThrownBy(() ->
                        client.patch()
                                .uri("/api/v1/atlas/places/{id}/category", UUID.randomUUID())
                                .body(new UpdatePlaceCategoryRequest(PlaceCategory.PHARMACY, null))
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);
    }

    @Test
    void updatesPersonalNoteTrimsClearsAndValidatesMaximumLength() {
        RestClient client = AtlasE2eSupport.client(port);
        UUID placeId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO places (
                    id, user_id, canonical_name, geom, coord_source,
                    category, category_source, derived_role, country_code
                )
                VALUES (
                    :id, :userId, 'Gobekli Tepe',
                    ST_SetSRID(ST_MakePoint(38.922, 37.223), 4326),
                    'TAKEOUT', 'LANDMARK', 'HEURISTIC', 'MUST_SEE', 'TR'
                )
                """,
                Map.of("id", placeId, "userId", AtlasE2eSupport.USER_ID));

        PlaceNoteStateView updated =
                client.patch()
                        .uri("/api/v1/atlas/places/{id}/note", placeId)
                        .body(new UpdatePlaceNoteRequest("  Pillars at sunset.  "))
                        .retrieve()
                        .body(PlaceNoteStateView.class);
        assertThat(updated).isNotNull();
        assertThat(updated.placeId()).isEqualTo(placeId);
        assertThat(updated.personalNote()).isEqualTo("Pillars at sunset.");

        AtlasPlacesResponse places =
                client.get().uri("/api/v1/atlas/places").retrieve().body(AtlasPlacesResponse.class);
        assertThat(places).isNotNull();
        assertThat(AtlasE2eSupport.findById(places.places(), placeId).personalNote())
                .isEqualTo("Pillars at sunset.");

        PlaceNoteStateView cleared =
                client.patch()
                        .uri("/api/v1/atlas/places/{id}/note", placeId)
                        .body(new UpdatePlaceNoteRequest("   "))
                        .retrieve()
                        .body(PlaceNoteStateView.class);
        assertThat(cleared).isNotNull();
        assertThat(cleared.personalNote()).isNull();

        String paddedMaximum =
                " " + "x".repeat(UpdatePlaceNoteRequest.MAX_PERSONAL_NOTE_LENGTH) + " ";
        PlaceNoteStateView maximum =
                client.patch()
                        .uri("/api/v1/atlas/places/{id}/note", placeId)
                        .body(new UpdatePlaceNoteRequest(paddedMaximum))
                        .retrieve()
                        .body(PlaceNoteStateView.class);
        assertThat(maximum).isNotNull();
        assertThat(maximum.personalNote()).hasSize(UpdatePlaceNoteRequest.MAX_PERSONAL_NOTE_LENGTH);

        String tooLong = "x".repeat(UpdatePlaceNoteRequest.MAX_PERSONAL_NOTE_LENGTH + 1);
        assertThatThrownBy(() ->
                        client.patch()
                                .uri("/api/v1/atlas/places/{id}/note", placeId)
                                .body(new UpdatePlaceNoteRequest(tooLong))
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.BadRequest.class);

        assertThatThrownBy(() ->
                        client.patch()
                                .uri("/api/v1/atlas/places/{id}/note", UUID.randomUUID())
                                .body(new UpdatePlaceNoteRequest("Nowhere"))
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);
    }

    private static void verifyPlaceFiltering(RestClient client, SeededDataset ids) {
        AtlasPlacesResponse allPlaces =
                client.get().uri("/api/v1/atlas/places").retrieve().body(AtlasPlacesResponse.class);
        assertThat(allPlaces).isNotNull();
        assertThat(allPlaces.totalCount()).isEqualTo(4);
        AtlasPlaceView wawelView = AtlasE2eSupport.findById(allPlaces.places(), ids.wawelId());
        assertThat(wawelView.coordSource()).isEqualTo(CoordSource.TAKEOUT);
        assertThat(wawelView.photoUrl()).isNull();
        AtlasPlaceView hotelView = AtlasE2eSupport.findById(allPlaces.places(), ids.hotelId());
        assertThat(hotelView.coordSource()).isEqualTo(CoordSource.TAKEOUT);
        assertThat(hotelView.photoUrl())
                .isEqualTo(
                        "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a9/Kyoto.jpg/640px-Kyoto.jpg");

        AtlasPlacesResponse filteredByNoteAndList =
                client.get()
                        .uri(
                                "/api/v1/atlas/places?q=pierogi&list=Ulubione"
                                        + "&visitStatus=UNVISITED&derivedRole=FAVORITE&category=RESTAURANT")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(filteredByNoteAndList).isNotNull();
        assertThat(filteredByNoteAndList.places())
                .extracting(AtlasPlaceView::canonicalName)
                .containsExactly("Hala Targowa");

        AtlasPlacesResponse krakowBbox =
                client.get()
                        .uri("/api/v1/atlas/places?minLng=19.8&minLat=50.0&maxLng=20.0&maxLat=50.1")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(krakowBbox).isNotNull();
        assertThat(krakowBbox.totalCount()).isEqualTo(2);

        AtlasPlacesResponse byAdmin1Id =
                client.get()
                        .uri("/api/v1/atlas/places?admin1Id={admin1Id}", ids.plAdmin1Id())
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(byAdmin1Id).isNotNull();
        assertThat(byAdmin1Id.places())
                .extracting(AtlasPlaceView::canonicalName)
                .containsExactlyInAnyOrder("Wawel Royal Castle", "Hala Targowa");

        AtlasPlacesResponse literalWildcardPercent =
                client.get()
                        .uri("/api/v1/atlas/places?q={q}", "%")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(literalWildcardPercent).isNotNull();
        assertThat(literalWildcardPercent.totalCount()).isZero();

        AtlasPlacesResponse literalWildcardUnderscore =
                client.get()
                        .uri("/api/v1/atlas/places?q={q}", "_")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(literalWildcardUnderscore).isNotNull();
        assertThat(literalWildcardUnderscore.totalCount()).isZero();

        AtlasPlacesResponse visitedOnly =
                client.get()
                        .uri("/api/v1/atlas/places?visitStatus=VISITED")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(visitedOnly).isNotNull();
        assertThat(visitedOnly.places())
                .extracting(AtlasPlaceView::canonicalName)
                .containsExactly("Wawel Royal Castle");

        AtlasPlacesResponse triageOnly =
                client.get()
                        .uri("/api/v1/atlas/places?visitStatus=NEEDS_TRIAGE")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(triageOnly).isNotNull();
        assertThat(triageOnly.places())
                .extracting(AtlasPlaceView::canonicalName)
                .containsExactly("Fushimi Inari Taisha");
    }

    private static void verifyMultiSelectFilters(RestClient client) {
        AtlasPlacesResponse twoCategories =
                client.get()
                        .uri("/api/v1/atlas/places?category=LANDMARK&category=RESTAURANT")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(twoCategories).isNotNull();
        assertThat(twoCategories.places())
                .extracting(AtlasPlaceView::canonicalName)
                .containsExactlyInAnyOrder("Wawel Royal Castle", "Hala Targowa");

        AtlasPlacesResponse secondCategoryPair =
                client.get()
                        .uri("/api/v1/atlas/places?category=SACRAL&category=HOTEL")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(secondCategoryPair).isNotNull();
        assertThat(secondCategoryPair.totalCount()).isEqualTo(2);

        AtlasPlacesResponse twoLists =
                client.get()
                        .uri("/api/v1/atlas/places?list=Starred&list=Ulubione")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(twoLists).isNotNull();
        assertThat(twoLists.places())
                .extracting(AtlasPlaceView::canonicalName)
                .containsExactlyInAnyOrder(
                        "Wawel Royal Castle", "Hala Targowa", "Kyoto Garden Hotel");

        AtlasPlacesResponse twoListsAcrossImportSources =
                client.get()
                        .uri("/api/v1/atlas/places?list=Starred&list={wishlist}", "Want to go")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(twoListsAcrossImportSources).isNotNull();
        assertThat(twoListsAcrossImportSources.totalCount()).isEqualTo(3);

        AtlasPlacesResponse categoriesAndListsTogether =
                client.get()
                        .uri(
                                "/api/v1/atlas/places?category=LANDMARK&category=HOTEL"
                                        + "&list=Starred&list=Ulubione")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(categoriesAndListsTogether).isNotNull();
        assertThat(categoriesAndListsTogether.places())
                .extracting(AtlasPlaceView::canonicalName)
                .containsExactlyInAnyOrder("Wawel Royal Castle", "Kyoto Garden Hotel");

        AtlasPlacesResponse oldSingleValueUrls =
                client.get()
                        .uri("/api/v1/atlas/places?category=RESTAURANT&list=Ulubione")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(oldSingleValueUrls).isNotNull();
        assertThat(oldSingleValueUrls.places())
                .extracting(AtlasPlaceView::canonicalName)
                .containsExactly("Hala Targowa");

        AtlasPlacesResponse blankSelection =
                client.get()
                        .uri("/api/v1/atlas/places?category=&list=")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(blankSelection).isNotNull();
        assertThat(blankSelection.totalCount()).isEqualTo(4);
    }

    private void verifyAntimeridianBbox(RestClient client) {
        UUID fijiId = UUID.randomUUID();
        UUID samoaId = UUID.randomUUID();
        AtlasE2eSupport.insertPlaceWithoutRegion(jdbc, fijiId, "Fiji Reef", 179.5, -18.0);
        AtlasE2eSupport.insertPlaceWithoutRegion(jdbc, samoaId, "Samoa Bay", -175.0, -14.0);
        try {
            AtlasPlacesResponse pacific =
                    client.get()
                            .uri(
                                    "/api/v1/atlas/places?minLng=170.0&minLat=-25.0&maxLng=-170.0&maxLat=0.0")
                            .retrieve()
                            .body(AtlasPlacesResponse.class);
            assertThat(pacific).isNotNull();
            assertThat(pacific.places())
                    .extracting(AtlasPlaceView::canonicalName)
                    .containsExactlyInAnyOrder("Fiji Reef", "Samoa Bay");
        } finally {
            jdbc.update(
                    "DELETE FROM places WHERE id IN (:ids)",
                    Map.of("ids", List.of(fijiId, samoaId)));
        }
    }

    private static void verifyVisitStatusAndBulkUndo(RestClient client, SeededDataset ids) {
        PlaceVisitStateView hotelUpdated =
                client.patch()
                        .uri("/api/v1/atlas/places/{id}/visit-status", ids.hotelId())
                        .body(new UpdatePlaceVisitStatusRequest(VisitStatus.VISITED))
                        .retrieve()
                        .body(PlaceVisitStateView.class);
        assertThat(hotelUpdated).isNotNull();
        assertThat(hotelUpdated.status()).isEqualTo(VisitStatus.VISITED);
        assertThat(hotelUpdated.source()).isEqualTo(VisitSource.MANUAL_SINGLE);
        assertThat(hotelUpdated.previousState().status()).isEqualTo(VisitStatus.UNVISITED);

        BulkVisitStatusResultView bulkResult =
                client.patch()
                        .uri("/api/v1/atlas/places/bulk-visit-status")
                        .body(
                                new BulkVisitStatusRequest(
                                        List.of(ids.wawelId(), ids.halaId(), ids.fushimiId()),
                                        VisitStatus.VISITED))
                        .retrieve()
                        .body(BulkVisitStatusResultView.class);
        assertThat(bulkResult).isNotNull();
        assertThat(bulkResult.updatedCount()).isEqualTo(3);
        assertThat(bulkResult.previousStates()).hasSize(3);

        ResponseEntity<RestoreVisitStatesResultView> restored =
                client.post()
                        .uri("/api/v1/atlas/places/bulk-visit-status/restore")
                        .body(new RestoreVisitStatesRequest(bulkResult.previousStates()))
                        .retrieve()
                        .toEntity(RestoreVisitStatesResultView.class);
        assertThat(restored.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(restored.getBody()).isNotNull();
        assertThat(restored.getBody().restoredCount()).isEqualTo(3);

        AtlasPlacesResponse afterUndo =
                client.get()
                        .uri("/api/v1/atlas/places?countryCode=PL-API")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(afterUndo).isNotNull();
        AtlasPlaceView halaAfterUndo = AtlasE2eSupport.findById(afterUndo.places(), ids.halaId());
        assertThat(halaAfterUndo.visitStatus()).isEqualTo(VisitStatus.UNVISITED);
        assertThat(halaAfterUndo.visitSource()).isNull();
        assertThat(halaAfterUndo.derivedRole()).isEqualTo(DerivedRole.FAVORITE);

        AtlasPlaceView wawelAfterUndo = AtlasE2eSupport.findById(afterUndo.places(), ids.wawelId());
        assertThat(wawelAfterUndo.visitStatus()).isEqualTo(VisitStatus.VISITED);
        assertThat(wawelAfterUndo.visitSource()).isEqualTo(VisitSource.TIMELINE);
        assertThat(wawelAfterUndo.visitCount()).isEqualTo(2);

        BulkVisitStatusResultView noOpTriage =
                client.patch()
                        .uri("/api/v1/atlas/places/bulk-visit-status")
                        .body(
                                new BulkVisitStatusRequest(
                                        List.of(ids.wawelId()), VisitStatus.NEEDS_TRIAGE))
                        .retrieve()
                        .body(BulkVisitStatusResultView.class);
        assertThat(noOpTriage).isNotNull();
        assertThat(noOpTriage.updatedCount()).isZero();
        assertThat(noOpTriage.previousStates()).isEmpty();
    }

    private static void verifyErrorResponses(RestClient client, SeededDataset ids) {
        UUID unknownId = UUID.randomUUID();
        assertThatThrownBy(() ->
                        client.get()
                                .uri("/api/v1/atlas/places?minLng=19.0")
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.BadRequest.class);

        assertThatThrownBy(() ->
                        client.patch()
                                .uri("/api/v1/atlas/places/{id}/visit-status", unknownId)
                                .body(new UpdatePlaceVisitStatusRequest(VisitStatus.VISITED))
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);

        assertThatThrownBy(() ->
                        client.patch()
                                .uri("/api/v1/atlas/places/bulk-visit-status")
                                .body(
                                        new BulkVisitStatusRequest(
                                                List.of(unknownId), VisitStatus.VISITED))
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);

        assertThatThrownBy(() ->
                        client.post()
                                .uri("/api/v1/atlas/places/bulk-visit-status/restore")
                                .body(
                                        new RestoreVisitStatesRequest(
                                                List.of(
                                                        new VisitStateSnapshotView(
                                                                unknownId,
                                                                VisitStatus.UNVISITED,
                                                                null,
                                                                0,
                                                                null,
                                                                null))))
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);

        assertThatThrownBy(() ->
                        client.patch()
                                .uri("/api/v1/atlas/places/bulk-visit-status")
                                .body(new BulkVisitStatusRequest(List.of(), VisitStatus.VISITED))
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.BadRequest.class);

        VisitStateSnapshotView dupSnapshot =
                new VisitStateSnapshotView(
                        ids.halaId(), VisitStatus.UNVISITED, null, 0, null, null);
        assertThatThrownBy(() ->
                        client.post()
                                .uri("/api/v1/atlas/places/bulk-visit-status/restore")
                                .body(
                                        new RestoreVisitStatesRequest(
                                                List.of(dupSnapshot, dupSnapshot)))
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.BadRequest.class);

        VisitStateSnapshotView invalidVisitedSnapshot =
                new VisitStateSnapshotView(
                        ids.halaId(),
                        VisitStatus.VISITED,
                        VisitSource.MANUAL_SINGLE,
                        0,
                        null,
                        null);
        assertThatThrownBy(() ->
                        client.post()
                                .uri("/api/v1/atlas/places/bulk-visit-status/restore")
                                .body(
                                        new RestoreVisitStatesRequest(
                                                List.of(invalidVisitedSnapshot)))
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.BadRequest.class);
    }
}
