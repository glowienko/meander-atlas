package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.atlas.adapter.web.dto.BulkAssignListRequest;
import com.meanderatlas.atlas.adapter.web.dto.BulkAssignListResultView;
import com.meanderatlas.atlas.adapter.web.dto.ListAssignMode;
import com.meanderatlas.atlas.adapter.web.dto.PlaceListEntryRequest;
import com.meanderatlas.atlas.adapter.web.dto.PlaceListsStateView;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceListsRequest;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.ListKind;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ListApiE2eTest implements PostgisContainer {

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @BeforeEach
    @AfterEach
    void cleanupTestRows() {
        AtlasE2eSupport.cleanupTestRows(jdbc);
    }

    @Test
    void managesCustomListsViaBulkAssignAndSinglePlaceListsEndpoint() {
        RestClient client = AtlasE2eSupport.client(port);
        UUID placeA = UUID.randomUUID();
        UUID placeB = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO places (
                    id, user_id, canonical_name, geom, coord_source,
                    category, category_source, derived_role, country_code
                )
                VALUES
                    (:placeA, :userId, 'List Spot A', ST_SetSRID(ST_MakePoint(19.93, 50.05), 4326),
                     'TAKEOUT', 'LANDMARK', 'HEURISTIC', 'BACKLOG', 'PL'),
                    (:placeB, :userId, 'List Spot B', ST_SetSRID(ST_MakePoint(19.94, 50.06), 4326),
                     'TAKEOUT', 'HOTEL', 'HEURISTIC', 'BACKLOG', 'PL')
                """,
                Map.of("placeA", placeA, "placeB", placeB, "userId", AtlasE2eSupport.USER_ID));
        jdbc.update(
                """
                INSERT INTO place_memberships
                    (id, place_id, user_id, list_name, list_kind, note)
                VALUES
                    (:m1, :placeA, :userId, 'Want to go', 'WANT_TO_GO', 'Keep note'),
                    (:m2, :placeA, :userId, 'Reviews', 'REVIEW', 'My review'),
                    (:m3, :placeB, :userId, 'Want to go', 'WANT_TO_GO', NULL)
                """,
                Map.of(
                        "m1",
                        UUID.randomUUID(),
                        "m2",
                        UUID.randomUUID(),
                        "m3",
                        UUID.randomUUID(),
                        "placeA",
                        placeA,
                        "placeB",
                        placeB,
                        "userId",
                        AtlasE2eSupport.USER_ID));

        BulkAssignListResultView bulkCreated =
                client.post()
                        .uri("/api/v1/atlas/lists/bulk-assign")
                        .body(
                                new BulkAssignListRequest(
                                        List.of(placeA, placeB),
                                        "Summer Krakow",
                                        ListKind.CUSTOM,
                                        ListAssignMode.MOVE,
                                        null))
                        .retrieve()
                        .body(BulkAssignListResultView.class);
        assertThat(bulkCreated).isNotNull();
        assertThat(bulkCreated.assignedCount()).isEqualTo(2);
        assertThat(bulkCreated.removedCount()).isEqualTo(2);
        assertThat(bulkCreated.targetListName()).isEqualTo("Summer Krakow");

        AtlasPlacesResponse inCustomList =
                client.get()
                        .uri("/api/v1/atlas/places?list=Summer Krakow")
                        .retrieve()
                        .body(AtlasPlacesResponse.class);
        assertThat(inCustomList).isNotNull();
        assertThat(inCustomList.places()).hasSize(2);

        BulkAssignListResultView bulkRevised =
                client.post()
                        .uri("/api/v1/atlas/lists/bulk-assign")
                        .body(
                                new BulkAssignListRequest(
                                        List.of(placeA, placeB),
                                        "Summer Krakow",
                                        ListKind.WANT_TO_GO,
                                        ListAssignMode.ADD,
                                        null))
                        .retrieve()
                        .body(BulkAssignListResultView.class);
        assertThat(bulkRevised).isNotNull();
        assertThat(bulkRevised.assignedCount()).isEqualTo(2);
        assertThat(bulkRevised.listKind()).isEqualTo(ListKind.WANT_TO_GO);
        assertThat(
                        jdbc.queryForList(
                                """
                                SELECT DISTINCT list_kind
                                FROM place_memberships
                                WHERE user_id = :userId
                                  AND list_name = 'Summer Krakow'
                                """,
                                Map.of("userId", AtlasE2eSupport.USER_ID),
                                String.class))
                .containsExactly("WANT_TO_GO");

        PlaceListsStateView updatedSingle =
                client.put()
                        .uri("/api/v1/atlas/places/{id}/lists", placeB)
                        .body(
                                new UpdatePlaceListsRequest(
                                        List.of(
                                                new PlaceListEntryRequest(
                                                        "Starred Hotels", ListKind.STARRED))))
                        .retrieve()
                        .body(PlaceListsStateView.class);
        assertThat(updatedSingle).isNotNull();
        assertThat(updatedSingle.derivedRole()).isEqualTo(DerivedRole.PREFERRED_HOTEL);
        assertThat(updatedSingle.memberships())
                .extracting(PlaceMembershipView::listName)
                .containsExactly("Starred Hotels");

        PlaceListsStateView downgradedSingle =
                client.put()
                        .uri("/api/v1/atlas/places/{id}/lists", placeB)
                        .body(
                                new UpdatePlaceListsRequest(
                                        List.of(
                                                new PlaceListEntryRequest(
                                                        "Starred Hotels", ListKind.CUSTOM))))
                        .retrieve()
                        .body(PlaceListsStateView.class);
        assertThat(downgradedSingle).isNotNull();
        assertThat(downgradedSingle.memberships())
                .singleElement()
                .satisfies(m -> assertThat(m.listKind()).isEqualTo(ListKind.CUSTOM));
        assertThat(downgradedSingle.derivedRole()).isEqualTo(DerivedRole.BACKLOG);

        PlaceListsStateView clearedSingle =
                client.put()
                        .uri("/api/v1/atlas/places/{id}/lists", placeA)
                        .body(new UpdatePlaceListsRequest(List.of()))
                        .retrieve()
                        .body(PlaceListsStateView.class);
        assertThat(clearedSingle).isNotNull();
        assertThat(clearedSingle.derivedRole()).isEqualTo(DerivedRole.BACKLOG);
        assertThat(clearedSingle.memberships())
                .extracting(PlaceMembershipView::listName)
                .containsExactly("Reviews");
    }
}
